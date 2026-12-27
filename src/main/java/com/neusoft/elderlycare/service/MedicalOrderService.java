package com.neusoft.elderlycare.service;

import com.neusoft.elderlycare.common.BusinessException;
import com.neusoft.elderlycare.common.RowUtil;
import com.neusoft.elderlycare.util.UserContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 药事闭环：医嘱（prescriber）→ 药师审核（review）→ 自动生成给药单（schedule）→ 护士执行给药（MAR）
 * → 批次库存 FEFO 扣减与流水。原“药房直接发药”入口保留兼容，但不再作为推荐路径。
 */
@Service
public class MedicalOrderService {

    private static final AtomicLong SEQ = new AtomicLong(System.currentTimeMillis() % 100000);
    private static final Map<String, List<String>> FREQ = new LinkedHashMap<>();
    static {
        FREQ.put("QD", List.of("08:00"));
        FREQ.put("BID", List.of("08:00", "20:00"));
        FREQ.put("TID", List.of("08:00", "12:00", "18:00"));
        FREQ.put("QID", List.of("08:00", "12:00", "16:00", "20:00"));
        FREQ.put("QN", List.of("21:00"));
        FREQ.put("QOD", List.of("08:00"));
        FREQ.put("PRN", List.of());
    }

    private final JdbcTemplate jdbc;
    private final StayService stayService;

    public MedicalOrderService(JdbcTemplate jdbc, StayService stayService) {
        this.jdbc = jdbc;
        this.stayService = stayService;
    }

    public List<Map<String, Object>> orders(String customerName, String status, String reviewStatus) {
        StringBuilder sql = new StringBuilder(
                "SELECT o.id, o.stay_id AS stayId, o.customer_id AS customerId, c.customer_name AS customerName, c.room_no AS roomNo, s.status AS stayStatus, "
                        + "o.medicine_id AS medicineId, m.name AS medicineName, m.spec, m.unit, m.is_special AS isSpecial, m.stock AS stock, "
                        + "o.dose, o.dose_unit AS doseUnit, o.route, o.frequency_code AS frequencyCode, o.start_date AS startDate, o.end_date AS endDate, "
                        + "o.prescriber_name AS prescriberName, o.signed_at AS signedAt, o.status, o.stop_reason AS stopReason, "
                        + "o.review_status AS reviewStatus, o.reviewed_by_name AS reviewedByName, o.reviewed_at AS reviewedAt, o.review_remark AS reviewRemark, o.remark "
                        + "FROM medical_order o JOIN customer c ON c.id = o.customer_id JOIN stay s ON s.id = o.stay_id "
                        + "JOIN medicine m ON m.id = o.medicine_id WHERE 1=1 ");
        List<Object> args = new ArrayList<>();
        if (StringUtils.hasText(customerName)) { sql.append(" AND c.customer_name LIKE ? "); args.add("%" + customerName.trim() + "%"); }
        if (StringUtils.hasText(status)) { sql.append(" AND o.status = ? "); args.add(status.trim()); }
        if (StringUtils.hasText(reviewStatus)) { sql.append(" AND o.review_status = ? "); args.add(reviewStatus.trim()); }
        sql.append(" ORDER BY o.id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> findOrder(Integer id) {
        return orders(null, null, null).stream().filter(o -> o.get("id") != null && ((Number) o.get("id")).longValue() == id.longValue()).findFirst()
                .orElseThrow(() -> new BusinessException(404, "医嘱不存在"));
    }

    public Map<String, Object> createOrder(Map<String, Object> body) {
        Integer customerId = toInt(body.get("customerId"));
        Integer stayIdParam = toInt(body.get("stayId"));
        Long stayId;
        Integer custId;
        if (stayIdParam != null) {
            List<Map<String, Object>> stays = jdbc.queryForList("SELECT * FROM stay WHERE id = ?", stayIdParam);
            if (stays.isEmpty() || !StayService.IN_HOUSE_STATUSES.contains(String.valueOf(stays.get(0).get("status")))) {
                throw new BusinessException(400, "入住周期不存在或已结束，不能开具医嘱");
            }
            stayId = ((Number) stays.get(0).get("id")).longValue();
            custId = ((Number) stays.get(0).get("customer_id")).intValue();
        } else {
            if (customerId == null) throw new BusinessException(400, "请选择客户");
            Map<String, Object> stay = stayService.findInHouseStay(customerId);
            if (stay == null) throw new BusinessException(400, "该客户当前不在住，不能开具医嘱");
            stayId = ((Number) stay.get("id")).longValue();
            custId = customerId;
        }
        Integer medicineId = toInt(body.get("medicineId"));
        if (medicineId == null) throw new BusinessException(400, "请选择药品");
        if (jdbc.queryForList("SELECT id FROM medicine WHERE id = ? AND is_deleted = 0", medicineId).isEmpty()) throw new BusinessException(404, "药品不存在");
        String dose = str(body.get("dose"));
        if (!StringUtils.hasText(dose)) throw new BusinessException(400, "请填写每次剂量");
        String freq = str(body.get("frequencyCode"));
        freq = freq == null ? "" : freq.trim().toUpperCase();
        if (!FREQ.containsKey(freq)) throw new BusinessException(400, "给药频次不合法，支持：" + String.join("/", FREQ.keySet()));
        LocalDate start = dateVal(body.get("startDate"));
        if (start == null) start = LocalDate.now();
        LocalDate end = dateVal(body.get("endDate"));
        if (end != null && end.isBefore(start)) throw new BusinessException(400, "结束日期不能早于开始日期");
        UserContext.LoginUser user = UserContext.require();
        String prescriberName = StringUtils.hasText(str(body.get("prescriberName"))) ? str(body.get("prescriberName")) : user.getNickname();
        Integer prescriberId = toInt(body.get("prescriberId"));
        String cols = "stay_id, customer_id, medicine_id, dose, dose_unit, route, frequency_code, start_date, end_date, prescriber_id, prescriber_name, remark";
        String sql = "INSERT INTO medical_order(" + cols + ") VALUES(" + String.join(",", java.util.Collections.nCopies(12, "?")) + ")";
        jdbc.update(sql, stayId, custId, medicineId, dose.trim(), str(body.get("doseUnit")), str(body.get("route")), freq, start, end,
                prescriberId == null ? user.getId() : prescriberId, prescriberName, str(body.get("remark")));
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        return findOrder(id);
    }

    /** 药师审核：通过后生成未来 7 天给药单；拒绝则停用 */
    @Transactional
    public Map<String, Object> reviewOrder(Integer id, Map<String, Object> body) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM medical_order WHERE id = ? FOR UPDATE", id);
        if (rows.isEmpty()) throw new BusinessException(404, "医嘱不存在");
        Map<String, Object> order = rows.get(0);
        if (!"PENDING".equals(String.valueOf(order.get("review_status")))) throw new BusinessException(400, "该医嘱已审核，不能重复审核");
        if (!"ACTIVE".equals(String.valueOf(order.get("status")))) throw new BusinessException(400, "该医嘱已停用，不能审核");
        boolean approve = approveFlag(body);
        UserContext.LoginUser user = UserContext.require();
        if (approve) {
            jdbc.update("UPDATE medical_order SET review_status = 'APPROVED', reviewed_by = ?, reviewed_by_name = ?, reviewed_at = NOW(), review_remark = ? WHERE id = ?",
                    user.getId(), user.getNickname(), str(body.get("remark")), id);
            generateSchedules(id);
        } else {
            String remark = str(body.get("remark"));
            jdbc.update("UPDATE medical_order SET review_status = 'REJECTED', reviewed_by = ?, reviewed_by_name = ?, reviewed_at = NOW(), review_remark = ?, status = 'STOPPED', stop_reason = ? WHERE id = ?",
                    user.getId(), user.getNickname(), remark, remark == null ? "药师审核拒绝" : remark, id);
        }
        return findOrder(id);
    }

    @Transactional
    public Map<String, Object> stopOrder(Integer id, String reason) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM medical_order WHERE id = ? FOR UPDATE", id);
        if (rows.isEmpty()) throw new BusinessException(404, "医嘱不存在");
        if ("STOPPED".equals(String.valueOf(rows.get(0).get("status")))) throw new BusinessException(400, "该医嘱已停用");
        jdbc.update("UPDATE medical_order SET status = 'STOPPED', stop_reason = ?, reviewed_by = COALESCE(reviewed_by, ?), reviewed_by_name = COALESCE(reviewed_by_name, ?) WHERE id = ?",
                reason == null ? "停用" : reason, UserContext.require().getId(), UserContext.require().getNickname(), id);
        jdbc.update("UPDATE medication_schedule SET status = 'CANCELLED', remark = COALESCE(remark, '医嘱停用，取消未执行给药') WHERE order_id = ? AND status = 'PENDING'", id);
        return findOrder(id);
    }

    public int generateSchedules(Integer orderId) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM medical_order WHERE id = ?", orderId);
        if (rows.isEmpty()) return 0;
        Map<String, Object> order = rows.get(0);
        if (!"ACTIVE".equals(String.valueOf(order.get("status"))) || !"APPROVED".equals(String.valueOf(order.get("review_status")))) return 0;
        List<String> times = FREQ.getOrDefault(String.valueOf(order.get("frequency_code")), List.of());
        if (times.isEmpty()) return 0;
        LocalDate start = dateVal(order.get("start_date"));
        if (start == null) start = LocalDate.now();
        LocalDate end = dateVal(order.get("end_date"));
        LocalDate from = start.isAfter(LocalDate.now()) ? start : LocalDate.now();
        LocalDate to = LocalDate.now().plusDays(6);
        if (end != null && end.isBefore(to)) to = end;
        int count = 0;
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            if ("QOD".equals(String.valueOf(order.get("frequency_code"))) && (java.time.temporal.ChronoUnit.DAYS.between(start, d) % 2 != 0)) continue;
            for (String t : times) {
                LocalDateTime plan = LocalDateTime.of(d, LocalTime.parse(t));
                count += jdbc.update("INSERT IGNORE INTO medication_schedule(order_id, stay_id, customer_id, medicine_id, plan_time, dose, status) VALUES(?,?,?,?,?,?, 'PENDING')",
                        orderId, order.get("stay_id"), order.get("customer_id"), order.get("medicine_id"), Timestamp.valueOf(plan), order.get("dose"));
            }
        }
        return count;
    }

    /** 调度任务：为执行中的医嘱补生成未来给药单，并把超时未执行的给药单标记为漏服、生成异常事件 */
    @Transactional
    public void generateDueSchedules() {
        List<Integer> orderIds = jdbc.queryForList("SELECT id FROM medical_order WHERE status = 'ACTIVE' AND review_status = 'APPROVED' AND start_date <= DATE_ADD(CURDATE(), INTERVAL 6 DAY) AND (end_date IS NULL OR end_date >= CURDATE())", Integer.class);
        for (Integer oid : orderIds) generateSchedules(oid);
        List<Map<String, Object>> stale = jdbc.queryForList("SELECT * FROM medication_schedule WHERE status = 'PENDING' AND plan_time < DATE_SUB(NOW(), INTERVAL 120 MINUTE)");
        for (Map<String, Object> s : stale) {
            int updated = jdbc.update("UPDATE medication_schedule SET status = 'MISSED', remark = COALESCE(remark, '超过给药时间窗未执行，系统标记漏服') WHERE id = ? AND status = 'PENDING'", s.get("id"));
            if (updated > 0) {
                jdbc.update("INSERT INTO nurse_event(customer_id, event_type, severity, description, status) VALUES(?, '给药漏服', '重要', ?, '待处理')",
                        s.get("customer_id"), "给药单#" + s.get("id") + " 计划时间 " + s.get("plan_time") + " 已超时未执行，请核查原因并补记处置");
            }
        }
    }

    public List<Map<String, Object>> schedules(String date, String status, String customerName) {
        LocalDate d = StringUtils.hasText(date) ? LocalDate.parse(date.trim().substring(0, 10)) : LocalDate.now();
        StringBuilder sql = new StringBuilder(
                "SELECT ms.id, ms.order_id AS orderId, ms.stay_id AS stayId, ms.customer_id AS customerId, c.customer_name AS customerName, c.room_no AS roomNo, "
                        + "ms.medicine_id AS medicineId, m.name AS medicineName, m.spec, m.unit, m.is_special AS isSpecial, ms.plan_time AS planTime, ms.dose, ms.status, "
                        + "ms.executed_by AS executedBy, ms.executed_name AS executedName, ms.executed_at AS executedAt, ms.checker_id AS checkerId, ms.checker_name AS checkerName, "
                        + "ms.batch_id AS batchId, ms.batch_no AS batchNo, ms.remark, o.frequency_code AS frequencyCode, o.review_status AS reviewStatus, o.end_date AS orderEndDate "
                        + "FROM medication_schedule ms JOIN customer c ON c.id = ms.customer_id JOIN medicine m ON m.id = ms.medicine_id JOIN medical_order o ON o.id = ms.order_id "
                        + "WHERE DATE(ms.plan_time) = ? ");
        List<Object> args = new ArrayList<>();
        args.add(d);
        if (StringUtils.hasText(status)) { sql.append(" AND ms.status = ? "); args.add(status.trim()); }
        if (StringUtils.hasText(customerName)) { sql.append(" AND c.customer_name LIKE ? "); args.add("%" + customerName.trim() + "%"); }
        sql.append(" ORDER BY ms.plan_time ASC, ms.id ASC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> findSchedule(Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT ms.id, ms.order_id AS orderId, ms.stay_id AS stayId, ms.customer_id AS customerId, c.customer_name AS customerName, "
                        + "ms.medicine_id AS medicineId, m.name AS medicineName, ms.plan_time AS planTime, ms.dose, ms.status, ms.executed_by AS executedBy, "
                        + "ms.executed_name AS executedName, ms.executed_at AS executedAt, ms.checker_id AS checkerId, ms.checker_name AS checkerName, "
                        + "ms.batch_id AS batchId, ms.batch_no AS batchNo, ms.remark FROM medication_schedule ms JOIN customer c ON c.id = ms.customer_id "
                        + "JOIN medicine m ON m.id = ms.medicine_id WHERE ms.id = ?", id);
        if (rows.isEmpty()) throw new BusinessException(404, "给药单不存在");
        return RowUtil.normalizeOne(rows.get(0));
    }

    /** 护士执行给药：校验医嘱状态/时间窗/过敏信息/特殊药品双人复核/批次效期库存，FEFO 扣减并写库存流水 */
    @Transactional
    public Map<String, Object> administer(Long scheduleId, Map<String, Object> body, UserContext.LoginUser nurse) {
        if (scheduleId == null) throw new BusinessException(400, "给药单ID不能为空");
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM medication_schedule WHERE id = ? FOR UPDATE", scheduleId);
        if (rows.isEmpty()) throw new BusinessException(404, "给药单不存在");
        Map<String, Object> sch = rows.get(0);
        String schStatus = String.valueOf(sch.get("status"));
        if (!"PENDING".equals(schStatus)) throw new BusinessException(400, "该给药单当前状态为【" + schStatus + "】，不能执行给药");
        Map<String, Object> order = jdbc.queryForMap("SELECT * FROM medical_order WHERE id = ?", sch.get("order_id"));
        if (!"ACTIVE".equals(String.valueOf(order.get("status"))) || !"APPROVED".equals(String.valueOf(order.get("review_status")))) {
            throw new BusinessException(400, "医嘱未审核通过或已停用，不能执行给药");
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime planTime = dateTimeVal(sch.get("plan_time"));
        if (now.isBefore(planTime.minusMinutes(30)) || now.isAfter(planTime.plusMinutes(120))) {
            throw new BusinessException(400, "不在给药时间窗内（计划 " + planTime.toLocalDate() + " " + planTime.toLocalTime().withSecond(0).withNano(0) + "，允许提前30分钟至延后120分钟执行）");
        }
        LocalDate today = LocalDate.now();
        LocalDate oStart = dateVal(order.get("start_date"));
        LocalDate oEnd = dateVal(order.get("end_date"));
        if (oStart != null && today.isBefore(oStart)) throw new BusinessException(400, "医嘱尚未到开始日期，不能执行");
        if (oEnd != null && today.isAfter(oEnd)) throw new BusinessException(400, "医嘱已超过结束日期，不能执行");
        Map<String, Object> med = jdbc.queryForMap("SELECT * FROM medicine WHERE id = ? AND is_deleted = 0", sch.get("medicine_id"));
        Map<String, Object> cust = jdbc.queryForMap("SELECT customer_name, attention FROM customer WHERE id = ?", sch.get("customer_id"));
        String attention = cust.get("attention") == null ? "" : String.valueOf(cust.get("attention"));
        String medName = String.valueOf(med.get("name"));
        if (StringUtils.hasText(attention) && !attention.contains("无") && (attention.contains(medName) || attention.contains("过敏")) && !isTrue(body.get("overrideAllergy"))) {
            throw new BusinessException(400, "患者注意事项/过敏信息（" + attention + "）可能涉及本品，需医生确认后填写 overrideAllergy=true 才可执行");
        }
        Integer checkerId = toInt(body.get("checkerId"));
        String checkerName = null;
        if (checkerId != null) {
            if (checkerId.equals(nurse.getId())) throw new BusinessException(400, "复核人不能是执行给药的本人");
            List<Map<String, Object>> cu = jdbc.queryForList("SELECT id, nickname FROM `user` WHERE id = ? AND is_deleted = 0", checkerId);
            if (cu.isEmpty()) throw new BusinessException(400, "复核人账号不存在或已停用");
            checkerName = String.valueOf(cu.get(0).get("nickname"));
        }
        if (med.get("is_special") != null && ((Number) med.get("is_special")).intValue() == 1 && checkerId == null) {
            throw new BusinessException(400, "特殊管理药品需双人复核：请选择复核人账号（checkerId）后再执行");
        }
        List<Map<String, Object>> batches = jdbc.queryForList(
                "SELECT * FROM medicine_batch WHERE medicine_id = ? AND qty_on_hand > 0 ORDER BY expiry_date ASC, id ASC FOR UPDATE", sch.get("medicine_id"));
        Map<String, Object> batch = null;
        for (Map<String, Object> b : batches) {
            LocalDate exp = dateVal(b.get("expiry_date"));
            if (exp != null && !exp.isBefore(today)) { batch = b; break; }
        }
        if (batch == null) throw new BusinessException(400, "无可用批次库存（库存不足或仅有已过期批次），禁止发药");
        String remark = str(body.get("remark"));
        String cols = "plan_id, customer_id, medicine_id, quantity, administer_time, administer_by, administer_name, checker_name, status, remark, schedule_id, stay_id, batch_id, batch_no";
        String sql = "INSERT INTO medication_record(" + cols + ") VALUES(?,?,?,1,NOW(),?,?,?,'已执行',?,?,?,?,?)";
        jdbc.update(sql, sch.get("order_id"), sch.get("customer_id"), sch.get("medicine_id"), nurse.getId(), nurse.getNickname(), checkerName,
                remark, scheduleId, sch.get("stay_id"), batch.get("id"), batch.get("batch_no"));
        int affected = jdbc.update("UPDATE medication_schedule SET status = 'ADMINISTERED', executed_by = ?, executed_name = ?, executed_at = NOW(), checker_id = ?, checker_name = ?, batch_id = ?, batch_no = ?, remark = COALESCE(?, remark) WHERE id = ? AND status = 'PENDING'",
                nurse.getId(), nurse.getNickname(), checkerId, checkerName, batch.get("id"), batch.get("batch_no"), remark, scheduleId);
        if (affected == 0) throw new BusinessException(409, "给药单已被处理，请刷新后重试");
        int stockAffected = jdbc.update("UPDATE medicine_batch SET qty_on_hand = qty_on_hand - 1 WHERE id = ? AND qty_on_hand >= 1", batch.get("id"));
        if (stockAffected == 0) throw new BusinessException(409, "批次库存不足，请刷新后重试");
        Long txnBatch = ((Number) batch.get("id")).longValue();
        jdbc.update("INSERT INTO medicine_stock_txn(batch_id, medicine_id, txn_type, quantity, ref_type, ref_id, operator_id, operator_name, remark) VALUES(?, ?, 'OUT', -1, 'MEDICATION', ?, ?, ?, ?)",
                txnBatch, sch.get("medicine_id"), scheduleId, nurse.getId(), nurse.getNickname(), "给药执行扣减（给药单#" + scheduleId + "）");
        syncMedicineStock(((Number) sch.get("medicine_id")).intValue());
        return findSchedule(scheduleId);
    }

    @Transactional
    public Map<String, Object> refuse(Long scheduleId, Map<String, Object> body, UserContext.LoginUser nurse) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM medication_schedule WHERE id = ? FOR UPDATE", scheduleId);
        if (rows.isEmpty()) throw new BusinessException(404, "给药单不存在");
        if (!"PENDING".equals(String.valueOf(rows.get(0).get("status")))) throw new BusinessException(400, "该给药单已处理");
        jdbc.update("UPDATE medication_schedule SET status = 'REFUSED', executed_by = ?, executed_name = ?, executed_at = NOW(), remark = ? WHERE id = ? AND status = 'PENDING'",
                nurse.getId(), nurse.getNickname(), str(body.get("remark")) == null ? "患者拒绝服药" : str(body.get("remark")), scheduleId);
        return findSchedule(scheduleId);
    }

    public List<Map<String, Object>> checkerOptions() {
        return RowUtil.normalize(jdbc.queryForList(
                "SELECT u.id, u.nickname FROM `user` u WHERE u.is_deleted = 0 AND u.role_id NOT IN (3,12,13) ORDER BY u.id"));
    }

    public List<Map<String, Object>> batches(Integer medicineId) {
        String sql = "SELECT b.*, CASE WHEN b.expiry_date < CURDATE() THEN 1 ELSE 0 END AS expired, "
                + "CASE WHEN b.expiry_date >= CURDATE() AND b.expiry_date <= DATE_ADD(CURDATE(), INTERVAL 30 DAY) THEN 1 ELSE 0 END AS expiringSoon, "
                + "m.name AS medicineName, m.unit, m.spec FROM medicine_batch b JOIN medicine m ON m.id = b.medicine_id WHERE m.is_deleted = 0 ";
        List<Object> args = new ArrayList<>();
        if (medicineId != null) { sql += " AND b.medicine_id = ? "; args.add(medicineId); }
        sql += " ORDER BY b.medicine_id, b.expiry_date, b.id";
        return RowUtil.normalize(jdbc.queryForList(sql, args.toArray()));
    }

    @Transactional
    public Map<String, Object> stockIn(Map<String, Object> body) {
        Integer medicineId = toInt(body.get("medicineId"));
        if (medicineId == null) throw new BusinessException(400, "请选择药品");
        if (jdbc.queryForList("SELECT id FROM medicine WHERE id = ? AND is_deleted = 0", medicineId).isEmpty()) throw new BusinessException(404, "药品不存在");
        String batchNo = str(body.get("batchNo"));
        if (!StringUtils.hasText(batchNo)) throw new BusinessException(400, "请填写批号");
        LocalDate expiry = dateVal(body.get("expiryDate"));
        if (expiry == null) throw new BusinessException(400, "请填写有效期");
        if (expiry.isBefore(LocalDate.now())) throw new BusinessException(400, "不能入库已过期的批次");
        Integer qty = toInt(body.get("quantity"));
        if (qty == null || qty <= 0) throw new BusinessException(400, "入库数量必须大于0");
        List<Map<String, Object>> exist = jdbc.queryForList("SELECT * FROM medicine_batch WHERE medicine_id = ? AND batch_no = ? FOR UPDATE", medicineId, batchNo.trim());
        Long batchId;
        if (exist.isEmpty()) {
            jdbc.update("INSERT INTO medicine_batch(medicine_id, batch_no, expiry_date, qty_on_hand, unit_cost) VALUES(?,?,?,?,?)",
                    medicineId, batchNo.trim(), expiry, qty, body.get("unitCost") == null ? null : new BigDecimal(String.valueOf(body.get("unitCost"))));
            batchId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        } else {
            LocalDate oldExp = dateVal(exist.get(0).get("expiry_date"));
            if (oldExp != null && !oldExp.equals(expiry)) throw new BusinessException(400, "同一批号的效期与已有记录不一致，请核对批号");
            jdbc.update("UPDATE medicine_batch SET qty_on_hand = qty_on_hand + ? WHERE id = ?", qty, exist.get(0).get("id"));
            batchId = ((Number) exist.get(0).get("id")).longValue();
        }
        UserContext.LoginUser user = UserContext.require();
        jdbc.update("INSERT INTO medicine_stock_txn(batch_id, medicine_id, txn_type, quantity, ref_type, operator_id, operator_name, remark) VALUES(?, ?, 'IN', ?, 'MANUAL', ?, ?, ?)",
                batchId, medicineId, qty, user.getId(), user.getNickname(), str(body.get("remark")));
        syncMedicineStock(medicineId);
        return findBatch(batchId);
    }

    public List<Map<String, Object>> stockTxns(Integer medicineId) {
        return RowUtil.normalize(jdbc.queryForList(
                "SELECT t.*, m.name AS medicineName, b.batch_no AS batchNo FROM medicine_stock_txn t JOIN medicine m ON m.id = t.medicine_id LEFT JOIN medicine_batch b ON b.id = t.batch_id "
                        + (medicineId == null ? "ORDER BY t.id DESC LIMIT 200" : "WHERE t.medicine_id = ? ORDER BY t.id DESC LIMIT 200"),
                medicineId == null ? new Object[0] : new Object[]{medicineId}));
    }

    public void syncMedicineStock(Integer medicineId) {
        jdbc.update("UPDATE medicine SET stock = (SELECT COALESCE(SUM(qty_on_hand), 0) FROM medicine_batch WHERE medicine_id = ?) WHERE id = ?", medicineId, medicineId);
    }

    private Map<String, Object> findBatch(Long id) {
        return batches(null).stream().filter(b -> ((Number) b.get("id")).longValue() == id).findFirst().orElse(null);
    }

    private boolean approveFlag(Map<String, Object> body) {
        if (body.containsKey("approve")) return isTrue(body.get("approve"));
        for (String key : List.of("reviewStatus", "status", "result")) {
            Object v = body.get(key);
            if (v != null) {
                String s = String.valueOf(v).trim();
                if (s.equalsIgnoreCase("APPROVED") || s.equalsIgnoreCase("PASS") || s.equalsIgnoreCase("true")) return true;
                if (s.equals("1")) return true;
                if (s.equalsIgnoreCase("REJECTED") || s.equalsIgnoreCase("REJECT") || s.equals("2") || s.equalsIgnoreCase("false")) return false;
            }
        }
        return false;
    }

    private boolean isTrue(Object v) {
        return "1".equals(String.valueOf(v)) || "true".equalsIgnoreCase(String.valueOf(v)) || Boolean.TRUE.equals(v);
    }

    private Integer toInt(Object v) {
        if (v == null || String.valueOf(v).isBlank()) return null;
        if (v instanceof Number n) return n.intValue();
        try { return Integer.parseInt(String.valueOf(v).trim()); } catch (NumberFormatException e) { throw new BusinessException(400, "参数格式不正确"); }
    }

    private String str(Object v) {
        return v == null ? null : String.valueOf(v).trim();
    }

    private LocalDate dateVal(Object v) {
        if (v == null) return null;
        if (v instanceof java.sql.Date d) return d.toLocalDate();
        if (v instanceof LocalDate d) return d;
        if (v instanceof LocalDateTime d) return d.toLocalDate();
        if (v instanceof Timestamp t) return t.toLocalDateTime().toLocalDate();
        String s = String.valueOf(v).trim();
        if (s.length() < 10) return null;
        try { return LocalDate.parse(s.substring(0, 10)); } catch (Exception e) { throw new BusinessException(400, "日期格式不正确"); }
    }

    private LocalDateTime dateTimeVal(Object v) {
        if (v == null) return null;
        if (v instanceof Timestamp t) return t.toLocalDateTime();
        if (v instanceof LocalDateTime d) return d;
        String s = String.valueOf(v).trim().replace('T', ' ');
        if (s.length() <= 10) return LocalDate.parse(s.substring(0, 10)).atStartOfDay();
        String norm = s.length() >= 19 ? s.substring(0, 19) : (s + " 00:00:00").substring(0, 19);
        return LocalDateTime.parse(norm, java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
    }
}
