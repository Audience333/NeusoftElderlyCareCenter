package com.neusoft.elderlycare.service;

import com.neusoft.elderlycare.common.BusinessException;
import com.neusoft.elderlycare.util.UserContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 入住周期（stay）领域服务：档案之外的一切“当前在住”状态都归属 stay。
 * 状态机：RESERVED -> IN_RESIDENCE <-> OUT/HOSPITAL -> DISCHARGED/DEAD；RESERVED -> CANCELLED。
 */
@Service
public class StayService {

    public static final String RESERVED = "RESERVED";
    public static final String IN_RESIDENCE = "IN_RESIDENCE";
    public static final String OUT = "OUT";
    public static final String HOSPITAL = "HOSPITAL";
    public static final String DISCHARGED = "DISCHARGED";
    public static final String DEAD = "DEAD";
    public static final String CANCELLED = "CANCELLED";

    public static final Set<String> ACTIVE_STATUSES = Set.of(RESERVED, IN_RESIDENCE, OUT, HOSPITAL);
    public static final Set<String> IN_HOUSE_STATUSES = Set.of(IN_RESIDENCE, OUT, HOSPITAL);
    public static final Set<String> TERMINAL_STATUSES = Set.of(DISCHARGED, DEAD, CANCELLED);

    private final JdbcTemplate jdbc;
    private final BedStateService bedStateService;

    public StayService(JdbcTemplate jdbc, BedStateService bedStateService) {
        this.jdbc = jdbc;
        this.bedStateService = bedStateService;
    }

    // ===================== 查询 =====================

    public Map<String, Object> findActiveStay(Integer customerId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM stay WHERE customer_id = ? AND status IN ('RESERVED','IN_RESIDENCE','OUT','HOSPITAL') ORDER BY id DESC LIMIT 1", customerId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public Map<String, Object> findInHouseStay(Integer customerId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM stay WHERE customer_id = ? AND status IN ('IN_RESIDENCE','OUT','HOSPITAL') ORDER BY id DESC LIMIT 1", customerId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public Map<String, Object> findStay(Long stayId) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM stay WHERE id = ?", stayId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public Map<String, Object> findLatestStay(Integer customerId) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM stay WHERE customer_id = ? ORDER BY id DESC LIMIT 1", customerId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public boolean isInHouse(Integer customerId) {
        return findInHouseStay(customerId) != null;
    }

    /** 必须存在未结束的入住周期（含预约），否则说明客户已退住/未入住 */
    public Map<String, Object> requireInHouse(Integer customerId) {
        Map<String, Object> stay = findInHouseStay(customerId);
        if (stay == null) throw new BusinessException(400, "该客户当前不在住（已退住或尚未入住），不能执行该操作");
        return stay;
    }

    /** 必须是在住状态（外出/住院期间不能执行护理、发药等） */
    public Map<String, Object> requireInResidence(Integer customerId) {
        Map<String, Object> stay = findInHouseStay(customerId);
        if (stay == null) throw new BusinessException(400, "该客户当前不在住（已退住或尚未入住），不能执行该操作");
        if (!IN_RESIDENCE.equals(String.valueOf(stay.get("status")))) {
            throw new BusinessException(400, "该客户当前状态为【" + statusText(String.valueOf(stay.get("status"))) + "】，不能执行该操作");
        }
        return stay;
    }

    public String statusText(String status) {
        return switch (status == null ? "" : status) {
            case RESERVED -> "预约入住";
            case IN_RESIDENCE -> "在住";
            case OUT -> "外出";
            case HOSPITAL -> "住院";
            case DISCHARGED -> "已退住";
            case DEAD -> "死亡退住";
            case CANCELLED -> "预约已取消";
            default -> status;
        };
    }

    // ===================== 入住 / 预约 =====================

    @Transactional
    public Map<String, Object> createStay(Integer customerId, Integer bedId, LocalDate checkinDate, LocalDate expiryDate,
                                          Integer levelId, Integer workerId, String stayType, String admissionSource) {
        if (findActiveStay(customerId) != null) {
            throw new BusinessException(400, "该客户已存在未结束的入住周期，请先办理退住");
        }
        if (bedId == null) throw new BusinessException(400, "请选择床位");
        LocalDate today = LocalDate.now();
        if (checkinDate == null) checkinDate = today;
        boolean reserved = checkinDate.isAfter(today);
        Map<String, Object> customer = jdbc.queryForMap("SELECT * FROM customer WHERE id = ?", customerId);
        Integer sex = customer.get("customer_sex") == null ? null : ((Number) customer.get("customer_sex")).intValue();
        bedStateService.assertAssignable(bedId, sex);
        String type = StringUtils.hasText(stayType) ? stayType : "LONG_TERM";
        String status = reserved ? RESERVED : IN_RESIDENCE;
        String stayNo = "ST" + customerId + "-" + System.currentTimeMillis();
        String cols = "stay_no, customer_id, status, stay_type, planned_checkin_date, actual_checkin_date, planned_checkout_date, "
                + "level_id, primary_worker_id, admission_source, current_bed_id";
        String marks = String.join(",", java.util.Collections.nCopies(11, "?"));
        jdbc.update("INSERT INTO stay(" + cols + ") VALUES(" + marks + ")",
                stayNo, customerId, status, type, checkinDate, reserved ? null : checkinDate, expiryDate, levelId, workerId, admissionSource, bedId);
        Long stayId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        Map<String, Object> bed = jdbc.queryForMap("SELECT bed_no, room_no FROM bed WHERE id = ?", bedId);
        String detail = (customer.get("building_no") == null ? "606" : customer.get("building_no")) + "#" + bed.get("bed_no");
        if (reserved) {
            insertOccupancy(customerId, bedId, stayId, checkinDate, expiryDate, RESERVED, detail, "RESERVE");
            Integer hold = jdbc.queryForObject("SELECT COUNT(*) FROM bed_hold WHERE bed_id = ? AND status = '生效中' AND end_date >= ?", Integer.class, bedId, today);
            if (hold != null && hold > 0) throw new BusinessException(400, "床位处于保留/预约锁定中");
            jdbc.update("UPDATE bed SET hold_expire_date = ? WHERE id = ? AND bed_status = 1 AND (hold_expire_date IS NULL OR hold_expire_date < ?)", checkinDate, bedId, checkinDate);
            jdbc.update("UPDATE customer SET stay_status = 'RESERVED' WHERE id = ?", customerId);
        } else {
            insertOccupancy(customerId, bedId, stayId, checkinDate, expiryDate, "ACTIVE", detail, "CHECKIN");
            bedStateService.occupy(bedId, stayId, 2);
            jdbc.update("UPDATE customer SET stay_status = 'IN_RESIDENCE' WHERE id = ?", customerId);
            bedStateService.logBedStatus(bedId, "空闲/可分配", "占用(周期#" + stayId + ")", "入住登记占用");
        }
        logStay(stayId, null, status, reserved ? "预约入住" : "入住登记");
        return findStay(stayId);
    }

    private String building(Map<String, Object> customer) {
        Object b = customer.get("building_no");
        return b == null || String.valueOf(b).isBlank() ? "606" : String.valueOf(b);
    }

    private void insertOccupancy(Integer customerId, Integer bedId, Long stayId, LocalDate start, LocalDate end,
                                 String status, String detail, String endReason) {
        String cols = "start_date, end_date, bed_details, customer_id, bed_id, is_deleted, stay_id, status, created_by";
        String marks = String.join(",", java.util.Collections.nCopies(9, "?"));
        jdbc.update("INSERT INTO beddetails(" + cols + ") VALUES(" + marks + ")",
                start, end, detail, customerId, bedId, "ACTIVE".equals(status) || "RESERVED".equals(status) ? 0 : 1,
                stayId, status, UserContext.getUserId());
    }

    @Transactional
    public void activateReserved(Long stayId) {
        Map<String, Object> stay = findStay(stayId);
        if (stay == null || !RESERVED.equals(String.valueOf(stay.get("status")))) return;
        Integer customerId = ((Number) stay.get("customer_id")).intValue();
        Integer bedId = stay.get("current_bed_id") == null ? null : ((Number) stay.get("current_bed_id")).intValue();
        if (bedId == null) throw new BusinessException(400, "预约记录缺少床位，无法办理入住");
        bedStateService.assertReservableForActivation(bedId);
        bedStateService.occupy(bedId, stayId, 2);
        jdbc.update("UPDATE beddetails SET status = 'ACTIVE', is_deleted = 0 WHERE stay_id = ? AND status = 'RESERVED'", stayId);
        jdbc.update("UPDATE stay SET status = 'IN_RESIDENCE', actual_checkin_date = CURDATE() WHERE id = ?", stayId);
        jdbc.update("UPDATE customer SET stay_status = 'IN_RESIDENCE' WHERE id = ?", customerId);
        logStay(stayId, RESERVED, IN_RESIDENCE, "预约到期自动/手动转在住");
        bedStateService.logBedStatus(bedId, "空闲/已预约", "占用(周期#" + stayId + ")", "预约入住激活");
        notifyFamily(customerId, "入住通知", "预约入住已激活", "预约入住日期已到，已为老人办理在住登记。");
    }

    @Transactional
    public void cancelReserved(Long stayId, String reason) {
        Map<String, Object> stay = findStay(stayId);
        if (stay == null || !RESERVED.equals(String.valueOf(stay.get("status")))) {
            throw new BusinessException(400, "只有预约中的入住周期可以取消");
        }
        Integer customerId = ((Number) stay.get("customer_id")).intValue();
        Integer bedId = stay.get("current_bed_id") == null ? null : ((Number) stay.get("current_bed_id")).intValue();
        jdbc.update("UPDATE beddetails SET status = 'ENDED', is_deleted = 1, end_date = CURDATE(), end_reason = 'RESERVATION_CANCEL' WHERE stay_id = ? AND status = 'RESERVED'", stayId);
        if (bedId != null) {
            Object planned = stay.get("planned_checkin_date");
            LocalDate plannedDate = planned == null ? null : (planned instanceof java.sql.Date d ? d.toLocalDate() : LocalDate.parse(String.valueOf(planned).substring(0, 10)));
            jdbc.update("UPDATE bed SET hold_expire_date = NULL WHERE id = ? AND current_stay_id IS NULL AND hold_expire_date = ?", bedId, plannedDate);
        }
        jdbc.update("UPDATE stay SET status = 'CANCELLED', current_bed_id = NULL, checkout_reason = ? WHERE id = ?", reason, stayId);
        jdbc.update("UPDATE customer SET stay_status = 'CANCELLED', bed_id = NULL, room_no = NULL, building_no = NULL WHERE id = ?", customerId);
        logStay(stayId, RESERVED, CANCELLED, "取消预约：" + (reason == null ? "" : reason));
    }

    // ===================== 换床 / 外出 / 回院 =====================

    @Transactional
    public void onBedChanged(Long stayId, Integer newBedId, String reason) {
        Map<String, Object> stay = findStay(stayId);
        if (stay == null) throw new BusinessException(404, "入住周期不存在");
        String status = String.valueOf(stay.get("status"));
        if (!IN_HOUSE_STATUSES.contains(status)) throw new BusinessException(400, "只有未结束的入住周期可以换床");
        Integer customerId = ((Number) stay.get("customer_id")).intValue();
        Integer oldBedId = stay.get("current_bed_id") == null ? null : ((Number) stay.get("current_bed_id")).intValue();
        if (newBedId == null) throw new BusinessException(400, "请选择新床位");
        if (newBedId.equals(oldBedId)) return;
        Map<String, Object> customer = jdbc.queryForMap("SELECT * FROM customer WHERE id = ?", customerId);
        Integer sex = customer.get("customer_sex") == null ? null : ((Number) customer.get("customer_sex")).intValue();
        bedStateService.assertAssignable(newBedId, sex);
        if (oldBedId != null) {
            jdbc.update("UPDATE beddetails SET status = 'ENDED', is_deleted = 1, end_date = CURDATE(), end_reason = ? WHERE stay_id = ? AND status = 'ACTIVE'", reason, stayId);
            boolean terminal = customer.get("isolation_type") != null && StringUtils.hasText(String.valueOf(customer.get("isolation_type")));
            bedStateService.release(oldBedId, stayId, terminal, reason);
        }
        int newBedStatus = IN_RESIDENCE.equals(status) ? 2 : 3;
        bedStateService.occupy(newBedId, stayId, newBedStatus);
        Map<String, Object> newBed = jdbc.queryForMap("SELECT bed_no, room_no FROM bed WHERE id = ?", newBedId);
        String detail = building(customer) + "#" + newBed.get("bed_no");
        LocalDate end = stay.get("planned_checkout_date") == null ? null : java.time.LocalDate.parse(String.valueOf(stay.get("planned_checkout_date")).substring(0, 10));
        insertOccupancy(customerId, newBedId, stayId, LocalDate.now(), end, "ACTIVE", detail, reason);
        jdbc.update("UPDATE stay SET current_bed_id = ? WHERE id = ?", newBedId, stayId);
        jdbc.update("UPDATE customer SET bed_id = ?, room_no = ? WHERE id = ?", newBedId, String.valueOf(newBed.get("room_no")), customerId);
        bedStateService.logBedStatus(newBedId, "空闲/可分配", "占用(周期#" + stayId + ")", reason);
    }

    @Transactional
    public void markOut(Long stayId, String outType, String reason) {
        Map<String, Object> stay = findStay(stayId);
        if (stay == null) throw new BusinessException(404, "入住周期不存在");
        String old = String.valueOf(stay.get("status"));
        if (!IN_RESIDENCE.equals(old)) throw new BusinessException(400, "只有“在住”状态可以转为外出/住院，当前：" + statusText(old));
        String target = ("HOSPITAL".equals(outType) || "MEDICAL".equals(outType)) ? HOSPITAL : OUT;
        Integer customerId = ((Number) stay.get("customer_id")).intValue();
        jdbc.update("UPDATE stay SET status = ? WHERE id = ?", target, stayId);
        jdbc.update("UPDATE customer SET stay_status = ? WHERE id = ?", target, customerId);
        if (stay.get("current_bed_id") != null) {
            bedStateService.markOut(((Number) stay.get("current_bed_id")).intValue(), stayId);
        }
        logStay(stayId, old, target, reason == null ? "外出（生效）" : reason);
    }

    @Transactional
    public void markReturn(Long stayId, String reason) {
        Map<String, Object> stay = findStay(stayId);
        if (stay == null) throw new BusinessException(404, "入住周期不存在");
        String old = String.valueOf(stay.get("status"));
        if (!OUT.equals(old) && !HOSPITAL.equals(old)) throw new BusinessException(400, "当前并非外出/住院状态，无需登记回院");
        Integer customerId = ((Number) stay.get("customer_id")).intValue();
        jdbc.update("UPDATE stay SET status = 'IN_RESIDENCE' WHERE id = ?", stayId);
        jdbc.update("UPDATE customer SET stay_status = 'IN_RESIDENCE' WHERE id = ?", customerId);
        if (stay.get("current_bed_id") != null) {
            bedStateService.markReturn(((Number) stay.get("current_bed_id")).intValue(), stayId);
        }
        logStay(stayId, old, IN_RESIDENCE, reason == null ? "回院登记" : reason);
    }

    // ===================== 退住关闭 =====================

    @Transactional
    public void closeStay(Long stayId, int checkoutType, LocalDate checkoutDate, String reason) {
        Map<String, Object> stay = findStay(stayId);
        if (stay == null) throw new BusinessException(404, "入住周期不存在");
        String old = String.valueOf(stay.get("status"));
        if (TERMINAL_STATUSES.contains(old)) return;
        Integer customerId = ((Number) stay.get("customer_id")).intValue();
        if (RESERVED.equals(old)) {
            cancelReserved(stayId, reason);
            return;
        }
        if (checkoutDate == null) checkoutDate = LocalDate.now();
        Map<String, Object> customer = jdbc.queryForMap("SELECT * FROM customer WHERE id = ?", customerId);
        boolean terminal = customer.get("isolation_type") != null && StringUtils.hasText(String.valueOf(customer.get("isolation_type")));
        Integer bedId = stay.get("current_bed_id") == null ? null : ((Number) stay.get("current_bed_id")).intValue();
        String target = checkoutType == 1 ? DEAD : DISCHARGED;
        jdbc.update("UPDATE beddetails SET status = 'ENDED', is_deleted = 1, end_date = ?, end_reason = 'CHECKOUT' WHERE stay_id = ? AND status IN ('ACTIVE','RESERVED')", checkoutDate, stayId);
        jdbc.update("UPDATE stay SET status = ?, actual_checkout_date = ?, current_bed_id = NULL, checkout_type = ?, checkout_reason = ? WHERE id = ?",
                target, checkoutDate, checkoutType, reason, stayId);
        if (bedId != null) {
            bedStateService.release(bedId, stayId, terminal, "退住释放床位：" + (reason == null ? "" : reason));
        }
        jdbc.update("UPDATE customer SET stay_status = ?, isolation_type = NULL, level_id = NULL, user_id = -1, bed_id = NULL, room_no = NULL, building_no = NULL WHERE id = ?",
                target, customerId);
        logStay(stayId, old, target, "退住完成：" + (reason == null ? "" : reason));
        notifyFamily(customerId, "退住办理", "退住办理完成通知",
                "老人【" + customer.get("customer_name") + "】的退住已办理完成，相关费用请关注结算单与账单。");
    }

    // ===================== 同步辅助 =====================

    public void syncLevel(Integer customerId, Integer levelId) {
        jdbc.update("UPDATE stay SET level_id = ? WHERE customer_id = ? AND status IN ('RESERVED','IN_RESIDENCE','OUT','HOSPITAL')", levelId, customerId);
        jdbc.update("UPDATE customer SET level_id = ? WHERE id = ?", levelId, customerId);
    }

    public void syncWorker(Integer customerId, Integer workerId) {
        jdbc.update("UPDATE stay SET primary_worker_id = ? WHERE customer_id = ? AND status IN ('RESERVED','IN_RESIDENCE','OUT','HOSPITAL')", workerId, customerId);
        jdbc.update("UPDATE customer SET user_id = ? WHERE id = ?", workerId, customerId);
    }

    public void syncCheckoutDate(Integer customerId, LocalDate date) {
        jdbc.update("UPDATE stay SET planned_checkout_date = ? WHERE customer_id = ? AND status IN ('RESERVED','IN_RESIDENCE','OUT','HOSPITAL')", date, customerId);
        jdbc.update("UPDATE customer SET expiration_date = ? WHERE id = ?", date, customerId);
        jdbc.update("UPDATE beddetails SET end_date = ? WHERE customer_id = ? AND status IN ('ACTIVE','RESERVED')", date, customerId);
    }

    public void notifyFamily(Integer customerId, String type, String title, String content) {
        List<Integer> userIds = jdbc.queryForList("SELECT user_id FROM family_customer WHERE customer_id = ?", Integer.class, customerId);
        for (Integer userId : userIds) {
            jdbc.update("INSERT INTO notification_record(customer_id, user_id, notify_type, title, content) VALUES(?,?,?,?,?)",
                    customerId, userId, type, title, content);
        }
    }

    public void logStay(Long stayId, String oldStatus, String newStatus, String reason) {
        UserContext.LoginUser user = UserContext.get();
        jdbc.update("INSERT INTO stay_status_log(stay_id, old_status, new_status, reason, operator_id, operator_name) VALUES(?,?,?,?,?,?)",
                stayId, oldStatus, newStatus, reason, user == null ? null : user.getId(), user == null ? "系统" : user.getNickname());
    }
}
