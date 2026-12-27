package com.neusoft.elderlycare.service;

import com.neusoft.elderlycare.common.BusinessException;
import com.neusoft.elderlycare.common.FrequencyParser;
import com.neusoft.elderlycare.dto.NurseRecordRequest;
import com.neusoft.elderlycare.entity.NurseRecord;
import com.neusoft.elderlycare.util.UserContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 护理执行唯一入口：校验在住状态 / 有效期 / 剩余次数 / 执行频次，扣减权益并写护理记录；
 * 作废（或审核退回）时返还次数并保留作废痕迹，不物理删除。
 */
@Service
public class CareExecutionService {

    private static final AtomicLong SEQ = new AtomicLong(System.currentTimeMillis() % 100000);
    private final JdbcTemplate jdbc;
    private final StayService stayService;

    public CareExecutionService(JdbcTemplate jdbc, StayService stayService) {
        this.jdbc = jdbc;
        this.stayService = stayService;
    }

    @Transactional
    public NurseRecord executeForWorker(Integer workerId, NurseRecordRequest req) {
        if (req == null || req.getCustomerId() == null) throw new BusinessException(400, "请选择客户");
        List<Map<String, Object>> owners = jdbc.queryForList("SELECT user_id FROM customer WHERE id = ? AND is_deleted = 0", req.getCustomerId());
        if (owners.isEmpty() || owners.get(0).get("user_id") == null
                || ((Number) owners.get(0).get("user_id")).intValue() != workerId) {
            throw new BusinessException(403, "该客户不在您的服务范围内");
        }
        stayService.requireInResidence(req.getCustomerId());
        Long entitlementId = resolveEntitlementId(req);
        UserContext.LoginUser user = UserContext.require();
        int count = req.getNursingCount() == null ? 1 : req.getNursingCount();
        return executeCore(entitlementId, count, req.getNursingTime(), req.getNursingContent(), user.getId(), null, null);
    }

    private Long resolveEntitlementId(NurseRecordRequest req) {
        if (req.getCustomerNurseItemId() != null) {
            List<Map<String, Object>> rows = jdbc.queryForList("SELECT id, custormer_id, item_id FROM customernurseitem WHERE id = ?", req.getCustomerNurseItemId());
            if (rows.isEmpty()) throw new BusinessException(400, "客户护理项目不存在或已移除");
            Map<String, Object> row = rows.get(0);
            if (((Number) row.get("custormer_id")).intValue() != req.getCustomerId()) throw new BusinessException(400, "客户护理项目与客户不匹配");
            return ((Number) row.get("id")).longValue();
        }
        if (req.getItemId() == null) throw new BusinessException(400, "请选择护理项目");
        List<Long> ids = jdbc.queryForList(
                "SELECT id FROM customernurseitem WHERE custormer_id = ? AND item_id = ? AND (is_deleted IS NULL OR is_deleted = 0) AND COALESCE(status, 'ACTIVE') = 'ACTIVE' ORDER BY id DESC LIMIT 1",
                Long.class, req.getCustomerId(), req.getItemId());
        if (ids.isEmpty()) throw new BusinessException(400, "该客户未购买此护理项目或项目已失效，无法执行护理");
        return ids.get(0);
    }

    @Transactional
    public NurseRecord executeCore(Long entitlementId, int count, LocalDateTime time, String content,
                                   Integer operatorId, Long taskId, Boolean backfill) {
        if (entitlementId == null) throw new BusinessException(400, "缺少护理权益");
        if (count <= 0) throw new BusinessException(400, "护理数量必须大于0");
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime nursingTime = time == null ? now : time;
        if (nursingTime.isAfter(now.plusMinutes(5))) throw new BusinessException(400, "护理时间不能晚于当前时间");
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM customernurseitem WHERE id = ? FOR UPDATE", entitlementId);
        if (rows.isEmpty()) throw new BusinessException(404, "客户护理权益不存在");
        Map<String, Object> ent = rows.get(0);
        if (ent.get("is_deleted") != null && ((Number) ent.get("is_deleted")).intValue() == 1) throw new BusinessException(400, "护理项目已移除，无法执行");
        if (!"ACTIVE".equals(String.valueOf(ent.getOrDefault("status", "ACTIVE")))) throw new BusinessException(400, "护理权益已失效（" + ent.get("status") + "）");
        Integer customerId = ((Number) ent.get("custormer_id")).intValue();
        Integer itemId = ((Number) ent.get("item_id")).intValue();
        Map<String, Object> stay = stayService.findInHouseStay(customerId);
        if (stay == null || !StayService.IN_RESIDENCE.equals(String.valueOf(stay.get("status")))) {
            throw new BusinessException(400, "该客户当前不是在住状态，不能执行护理");
        }
        Long stayId = ((Number) stay.get("id")).longValue();
        LocalDate day = nursingTime.toLocalDate();
        LocalDate validFrom = dateVal(ent.get("valid_from"));
        LocalDate validTo = dateVal(ent.get("valid_to"));
        if (validFrom == null) validFrom = dateVal(ent.get("buy_time"));
        if (validTo == null) validTo = dateVal(ent.get("maturity_time"));
        if (validFrom != null && day.isBefore(validFrom)) throw new BusinessException(400, "护理项目尚未到生效日期（" + validFrom + "）");
        if (validTo != null && day.isAfter(validTo)) throw new BusinessException(400, "护理项目已于 " + validTo + " 到期，不能继续执行，请先续费");
        int total = intOr(ent.get("total_qty"), intOr(ent.get("nurse_number"), 0) + intOr(ent.get("used_qty"), 0));
        int used = intOr(ent.get("used_qty"), 0);
        int remaining = total - used;
        if (remaining < count) throw new BusinessException(400, "护理项目剩余次数不足（剩余 " + Math.max(remaining, 0) + " 次，本次需要 " + count + " 次）");
        checkFrequency(ent, entitlementId, day, nursingTime, count);
        Integer operator = operatorId;
        String operatorName = operator == null ? "系统" : jdbc.queryForList("SELECT nickname FROM `user` WHERE id = ?", String.class, operator).stream().findFirst().orElse("系统");
        String recordNo = "NR" + System.currentTimeMillis() + String.format("%04d", SEQ.incrementAndGet() % 10000);
        String sql = "INSERT INTO nurserecord(is_deleted, customer_id, item_id, nursing_time, nursing_content, nursing_count, user_id, "
                + "audit_status, stay_id, entitlement_id, record_no, status, task_id, is_backfill) VALUES(0,?,?,?,?,?,?,0,?,?,?,'VALID',?,?)";
        jdbc.update(sql, customerId, itemId, Timestamp.valueOf(nursingTime), content, count, operator == null ? 0 : operator,
                stayId, entitlementId, recordNo, taskId, Boolean.TRUE.equals(backfill) ? 1 : 0);
        Integer recordId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        int newUsed = used + count;
        jdbc.update("UPDATE customernurseitem SET used_qty = ?, nurse_number = ? WHERE id = ?", newUsed, Math.max(total - newUsed, 0), entitlementId);
        NurseRecord record = new NurseRecord();
        record.setId(recordId);
        record.setIsDeleted(0);
        record.setCustomerId(customerId);
        record.setItemId(itemId);
        record.setNursingTime(nursingTime);
        record.setNursingContent(content);
        record.setNursingCount(count);
        record.setUserId(operator == null ? 0 : operator);
        record.setUserName(operatorName);
        return record;
    }

    private void checkFrequency(Map<String, Object> ent, Long entitlementId, LocalDate day, LocalDateTime nursingTime, int count) {
        String cycle = str(ent.get("execution_cycle_snapshot"));
        String times = str(ent.get("execution_times_snapshot"));
        if (cycle == null || times == null) {
            List<Map<String, Object>> items = jdbc.queryForList("SELECT execution_cycle, execution_times FROM nursecontent WHERE id = ?", ent.get("item_id"));
            if (!items.isEmpty()) {
                if (cycle == null) cycle = str(items.get(0).get("execution_cycle"));
                if (times == null) times = str(items.get(0).get("execution_times"));
            }
        }
        FrequencyParser.Frequency f = FrequencyParser.parse(cycle, times);
        if (f == null) return;
        LocalDateTime ws = FrequencyParser.windowStart(f, nursingTime);
        LocalDateTime we = switch (f.cycle()) {
            case FrequencyParser.CYCLE_WEEK -> ws.plusWeeks(1);
            case FrequencyParser.CYCLE_MONTH -> ws.plusMonths(1);
            default -> ws.plusDays(1);
        };
        Integer usedInWindow = jdbc.queryForObject(
                "SELECT COALESCE(SUM(nursing_count), 0) FROM nurserecord WHERE entitlement_id = ? AND status = 'VALID' AND is_deleted = 0 AND nursing_time >= ? AND nursing_time < ?",
                Integer.class, entitlementId, Timestamp.valueOf(ws), Timestamp.valueOf(we));
        int used = usedInWindow == null ? 0 : usedInWindow;
        if (used + count > f.times()) {
            throw new BusinessException(400, "超出执行频次限制（每周期最多 " + f.times() + " 次，本周期已执行 " + used + " 次）");
        }
    }

    /** 作废护理记录并返还次数（管理员删除 / 健康管家撤回 / 护士审核退回共用） */
    @Transactional
    public void voidRecord(Integer recordId, String reason, String operatorName, Integer operatorId) {
        if (recordId == null) throw new BusinessException(400, "护理记录ID不能为空");
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM nurserecord WHERE id = ? FOR UPDATE", recordId);
        if (rows.isEmpty() || (rows.get(0).get("is_deleted") != null && ((Number) rows.get(0).get("is_deleted")).intValue() == 1)
                || "VOIDED".equals(String.valueOf(rows.get(0).get("status")))) {
            throw new BusinessException(400, "护理记录不存在或已作废");
        }
        Map<String, Object> rec = rows.get(0);
        int count = intOr(rec.get("nursing_count"), 0);
        Long entId = rec.get("entitlement_id") == null ? null : ((Number) rec.get("entitlement_id")).longValue();
        jdbc.update("UPDATE nurserecord SET is_deleted = 1, status = 'VOIDED', void_reason = ?, voided_by = ?, voided_at = NOW() WHERE id = ?",
                StringUtils.hasText(reason) ? reason : "作废", operatorName, recordId);
        if (entId != null) {
            List<Map<String, Object>> ents = jdbc.queryForList("SELECT * FROM customernurseitem WHERE id = ? FOR UPDATE", entId);
            if (!ents.isEmpty()) {
                Map<String, Object> ent = ents.get(0);
                int used = intOr(ent.get("used_qty"), 0);
                int total = intOr(ent.get("total_qty"), intOr(ent.get("nurse_number"), 0) + used);
                int newUsed = Math.max(used - count, 0);
                jdbc.update("UPDATE customernurseitem SET used_qty = ?, nurse_number = ? WHERE id = ?", newUsed, Math.max(total - newUsed, 0), entId);
            }
        }
    }

    private Integer intOr(Object v, int def) {
        return v == null ? def : ((Number) v).intValue();
    }

    private String str(Object v) {
        return v == null ? null : String.valueOf(v);
    }

    private LocalDate dateVal(Object v) {
        if (v == null) return null;
        if (v instanceof java.sql.Date d) return d.toLocalDate();
        if (v instanceof LocalDate d) return d;
        String s = String.valueOf(v).trim();
        return s.length() >= 10 ? LocalDate.parse(s.substring(0, 10)) : null;
    }
}
