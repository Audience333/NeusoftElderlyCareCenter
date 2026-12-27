package com.neusoft.elderlycare.service;

import com.neusoft.elderlycare.common.BusinessException;
import com.neusoft.elderlycare.entity.Bed;
import com.neusoft.elderlycare.util.UserContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 床位状态唯一写入口：可用性判定、占用、释放、外出/回院、状态日志。
 * 所有床位状态变更（bad_status / service_status / current_stay_id）都应经过本服务。
 */
@Service
public class BedStateService {

    private final JdbcTemplate jdbc;

    public BedStateService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<String, Object> bedWithRoom(Integer bedId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT b.*, r.room_status, r.gender_policy, r.room_type, r.room_floor FROM bed b LEFT JOIN room r ON r.room_no = b.room_no WHERE b.id = ?", bedId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** 统一的床位可分配性判定；返回 null 表示可用，否则返回不可用原因 */
    public String unavailabilityReason(Integer bedId, Integer customerSex, boolean ignoreHold) {
        Map<String, Object> bed = bedWithRoom(bedId);
        if (bed == null) return "床位不存在";
        return unavailabilityReason(bed, customerSex, ignoreHold);
    }

    public String unavailabilityReason(Map<String, Object> bed, Integer customerSex, boolean ignoreHold) {
        String service = bed.get("service_status") == null ? "NORMAL" : String.valueOf(bed.get("service_status"));
        Integer active = bed.get("is_active") == null ? 1 : ((Number) bed.get("is_active")).intValue();
        Integer bedStatus = bed.get("bed_status") == null ? 1 : ((Number) bed.get("bed_status")).intValue();
        if (active == 0 || "SCRAPPED".equals(service) || "DISABLED".equals(service)) return "床位已停用或报废";
        if ("CLEANING".equals(service) || "DISINFECTING".equals(service)) return "床位待清洁/终末消毒，尚不可分配";
        if ("FAULT_PENDING".equals(service) || "MAINTENANCE".equals(service)) return "床位处于维修状态";
        if (!"NORMAL".equals(service)) return "床位服务状态异常";
        if (bed.get("current_stay_id") != null || bedStatus != 1) return "床位已被占用";
        String roomStatus = bed.get("room_status") == null ? "正常" : String.valueOf(bed.get("room_status"));
        if (!"正常".equals(roomStatus)) return "房间当前停用（" + roomStatus + "）";
        String policy = bed.get("gender_policy") == null ? "不限" : String.valueOf(bed.get("gender_policy")).trim();
        if (customerSex != null) {
            if (("男".equals(policy) || "MALE".equalsIgnoreCase(policy)) && customerSex != 0) return "该房间性别政策为【男】，不能安排女性住户";
            if (("女".equals(policy) || "FEMALE".equalsIgnoreCase(policy)) && customerSex != 1) return "该房间性别政策为【女】，不能安排男性住户";
        }
        if (!ignoreHold) {
            Object hold = bed.get("hold_expire_date");
            if (hold != null) {
                LocalDate expire = hold instanceof java.sql.Date d ? d.toLocalDate() : LocalDate.parse(String.valueOf(hold).substring(0, 10));
                if (!expire.isBefore(LocalDate.now())) return "床位已被预约锁定至 " + expire;
            }
            Integer holds = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM bed_hold WHERE bed_id = ? AND status = '生效中' AND end_date >= CURDATE()", Integer.class,
                    ((Number) bed.get("id")).intValue());
            if (holds != null && holds > 0) return "床位处于保留/预约锁定中";
        }
        return null;
    }

    public boolean isAvailable(Bed bed) {
        if (bed == null || bed.getId() == null) return false;
        return unavailabilityReason(bed.getId(), null, false) == null;
    }

    public boolean isAvailable(Integer bedId) {
        return bedId != null && unavailabilityReason(bedId, null, false) == null;
    }

    /** 入住/调换/应急调换前校验，不满足直接抛业务异常 */
    public void assertAssignable(Integer bedId, Integer customerSex) {
        String reason = unavailabilityReason(bedId, customerSex, false);
        if (reason != null) throw new BusinessException(400, reason);
    }

    /** 预约入住到期激活时使用：忽略本预约自身的 hold_expire_date，但其他占用/维修/房间停用仍校验 */
    public void assertReservableForActivation(Integer bedId) {
        String reason = unavailabilityReason(bedId, null, true);
        if (reason != null) throw new BusinessException(400, "预约床位当前不可激活：" + reason);
    }

    public void occupy(Integer bedId, Long stayId, int bedStatus) {
        int affected = jdbc.update("UPDATE bed SET bed_status = ?, current_stay_id = ?, hold_expire_date = NULL "
                        + "WHERE id = ? AND current_stay_id IS NULL AND bed_status = 1 AND service_status = 'NORMAL' AND is_active = 1",
                bedStatus, stayId, bedId);
        if (affected == 0) throw new BusinessException(409, "床位已被占用或状态已变化，请刷新后重试");
    }

    public void markOut(Integer bedId, Long stayId) {
        if (bedId == null) return;
        jdbc.update("UPDATE bed SET bed_status = 3 WHERE id = ? AND current_stay_id = ?", bedId, stayId);
    }

    public void markReturn(Integer bedId, Long stayId) {
        if (bedId == null) return;
        jdbc.update("UPDATE bed SET bed_status = 2 WHERE id = ? AND current_stay_id = ? AND bed_status = 3", bedId, stayId);
    }

    /**
     * 释放床位（退住/换床/归档）。expectedStayId 必须与床位当前占用周期一致，防止旧住户操作误释放新住户床位。
     * 释放后正常床进入待清洁/待终末消毒，故障床保留故障状态。
     */
    public void release(Integer bedId, Long expectedStayId, boolean terminal, String reason) {
        if (bedId == null) return;
        Map<String, Object> bed = bedWithRoom(bedId);
        if (bed == null) return;
        Long current = bed.get("current_stay_id") == null ? null : ((Number) bed.get("current_stay_id")).longValue();
        if (expectedStayId != null && !expectedStayId.equals(current)) {
            throw new BusinessException(409, "床位占用关系已变化，无法释放（可能已分配给其他住户），请刷新后重试");
        }
        if (expectedStayId == null && current != null) {
            throw new BusinessException(409, "床位正由入住周期占用，不能直接释放");
        }
        String oldText = "bed_status=" + bed.get("bed_status") + ",service_status=" + bed.get("service_status");
        String service = bed.get("service_status") == null ? "NORMAL" : String.valueOf(bed.get("service_status"));
        boolean normalService = "NORMAL".equals(service) || "CLEANING".equals(service) || "DISINFECTING".equals(service);
        String newService = normalService ? (terminal ? "DISINFECTING" : "CLEANING") : service;
        jdbc.update("UPDATE bed SET bed_status = 1, current_stay_id = NULL, hold_expire_date = NULL, service_status = ? WHERE id = ?", newService, bedId);
        if (normalService) {
            jdbc.update("INSERT INTO bed_cleaning_record(bed_id, cleaning_type, method, operator_name, status, remark) VALUES(?,?,?,?, '待执行', ?)",
                    bedId, terminal ? "TERMINAL" : "NORMAL", terminal ? "终末消毒（含物表、床品、设备）" : "常规清洁消毒", operatorName(), reason);
        }
        logBedStatus(bedId, oldText, "bed_status=1,service_status=" + newService, reason);
    }

    public void logBedStatus(Integer bedId, String oldStatus, String newStatus, String reason) {
        UserContext.LoginUser user = UserContext.get();
        jdbc.update("INSERT INTO bed_status_log(bed_id, old_status, new_status, reason, operator_id, operator_name) VALUES(?,?,?,?,?,?)",
                bedId, oldStatus, newStatus, reason, user == null ? null : user.getId(), user == null ? "系统" : user.getNickname());
    }

    public String operatorName() {
        UserContext.LoginUser user = UserContext.get();
        return user == null || !StringUtils.hasText(user.getNickname()) ? "系统" : user.getNickname();
    }
}
