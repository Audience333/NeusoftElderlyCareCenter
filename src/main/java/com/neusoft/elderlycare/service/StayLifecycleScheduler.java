package com.neusoft.elderlycare.service;

import com.neusoft.elderlycare.entity.Backdown;
import com.neusoft.elderlycare.entity.Outward;
import com.neusoft.elderlycare.mapper.BackdownMapper;
import com.neusoft.elderlycare.mapper.OutwardMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 生效日调度器（幂等，可重复执行）：
 *  - 预约入住到期激活
 *  - 已审批的外出/退住到生效日执行
 *  - 保留床位到期标记与提醒；过期预约锁自动解除
 *  - 药事给药单生成与漏服标记
 * 每天 00:05 执行一次，启动 30 秒后及之后每 10 分钟补跑一次，避免停机漏跑。
 */
@Component
public class StayLifecycleScheduler {

    private static final Logger log = LoggerFactory.getLogger(StayLifecycleScheduler.class);

    private final JdbcTemplate jdbc;
    private final StayService stayService;
    private final HealthService healthService;
    private final MedicalOrderService medicalOrderService;
    private final OutwardMapper outwardMapper;
    private final BackdownMapper backdownMapper;

    public StayLifecycleScheduler(JdbcTemplate jdbc, StayService stayService, HealthService healthService,
                                  MedicalOrderService medicalOrderService, OutwardMapper outwardMapper,
                                  BackdownMapper backdownMapper) {
        this.jdbc = jdbc;
        this.stayService = stayService;
        this.healthService = healthService;
        this.medicalOrderService = medicalOrderService;
        this.outwardMapper = outwardMapper;
        this.backdownMapper = backdownMapper;
    }

    @Scheduled(cron = "0 5 0 * * *")
    @Scheduled(initialDelay = 30000, fixedDelay = 600000)
    public void runDueTasks() {
        int activated = 0, outwardExecuted = 0, backdownExecuted = 0, errors = 0;
        try {
            List<Long> dueReservations = jdbc.queryForList(
                    "SELECT id FROM stay WHERE status = 'RESERVED' AND planned_checkin_date <= CURDATE() ORDER BY id", Long.class);
            for (Long id : dueReservations) {
                try { stayService.activateReserved(id); activated++; } catch (Exception e) { errors++; log.warn("预约入住激活失败 stay={}: {}", id, e.getMessage()); }
            }
            List<Integer> dueOutwards = jdbc.queryForList(
                    "SELECT id FROM outward WHERE is_deleted = 0 AND auditstatus = 1 AND executed_at IS NULL AND effective_date <= CURDATE() ORDER BY id", Integer.class);
            for (Integer id : dueOutwards) {
                try {
                    Outward o = outwardMapper.selectById(id);
                    if (o != null) { healthService.executeOutward(o, "系统调度"); outwardExecuted++; }
                } catch (Exception e) { errors++; log.warn("外出生效执行失败 outward={}: {}", id, e.getMessage()); }
            }
            List<Integer> dueBackdowns = jdbc.queryForList(
                    "SELECT id FROM backdown WHERE is_deleted = 0 AND auditstatus = 1 AND executed_at IS NULL AND effective_date <= CURDATE() ORDER BY id", Integer.class);
            for (Integer id : dueBackdowns) {
                try {
                    Backdown b = backdownMapper.selectById(id);
                    if (b != null && b.getEffectiveDate() != null) { healthService.executeBackdown(b, "系统调度"); backdownExecuted++; }
                } catch (Exception e) { errors++; log.warn("退住/保留生效执行失败 backdown={}: {}", id, e.getMessage()); }
            }
            int holdsExpired = jdbc.update("UPDATE bed_hold SET status = '已到期' WHERE status = '生效中' AND end_date < CURDATE()");
            jdbc.update("UPDATE bed SET hold_expire_date = NULL WHERE hold_expire_date < CURDATE() AND current_stay_id IS NULL");
            // 到期保留/预约自动处理：保留床位（在住）自动发起待审批退住申请；预约锁床/已无在住周期自动释放
            int holdsHandled = processExpiredHolds();
            medicalOrderService.generateDueSchedules();
            if (holdsHandled > 0) log.info("保留/预约到期自动处理 {} 条", holdsHandled);
            if (activated + outwardExecuted + backdownExecuted + holdsExpired > 0) {
                log.info("生效日调度完成：预约激活 {}，外出生效 {}，退住/保留生效 {}，保留到期 {}，失败 {}", activated, outwardExecuted, backdownExecuted, holdsExpired, errors);
            }
        } catch (Exception e) {
            log.error("生效日调度任务异常: {}", e.getMessage(), e);
        }
    }

    /** 到期保留/预约的自动动作（幂等：处理后在 bed_hold.auto_action 记录动作，不再重复处理） */
    private int processExpiredHolds() {
        int handled = 0;
        List<java.util.Map<String, Object>> holds = jdbc.queryForList(
                "SELECT h.id, h.customer_id, h.bed_id, h.hold_type, h.stay_id, s.status AS stay_status "
                        + "FROM bed_hold h LEFT JOIN stay s ON s.id = h.stay_id "
                        + "WHERE h.status = '已到期' AND (h.auto_action IS NULL OR h.auto_action = '')");
        for (java.util.Map<String, Object> h : holds) {
            int id = ((Number) h.get("id")).intValue();
            int customerId = ((Number) h.get("customer_id")).intValue();
            Long stayId = h.get("stay_id") == null ? null : ((Number) h.get("stay_id")).longValue();
            String holdType = h.get("hold_type") == null ? "" : String.valueOf(h.get("hold_type"));
            String stayStatus = h.get("stay_status") == null ? "" : String.valueOf(h.get("stay_status"));
            boolean retain = holdType.contains("保留") || "RETAIN".equalsIgnoreCase(holdType);
            boolean activeStay = stayId != null && StayService.IN_HOUSE_STATUSES.contains(stayStatus);
            if (retain && activeStay) {
                // 在住老人保留床位到期：自动发起退住申请（待院长/运营主管审批），不直接释放床位
                Integer pending = jdbc.queryForObject(
                        "SELECT COUNT(*) FROM backdown WHERE customer_id = ? AND is_deleted = 0 AND auditstatus = 0", Integer.class, customerId);
                if (pending == null || pending == 0) {
                    jdbc.update("INSERT INTO backdown(is_deleted, customer_id, retreattime, retreattype, retreatreason, auditstatus, stay_id, effective_date, remarks) "
                                    + "VALUES(0, ?, CURDATE(), 0, '保留床位到期，系统自动发起退住申请', 0, ?, CURDATE(), ?)",
                            customerId, stayId, "由保留床位#" + id + "到期自动生成，请院长/运营主管审批后生效");
                }
                jdbc.update("UPDATE bed_hold SET auto_action = 'AUTO_CHECKOUT_REQUEST' WHERE id = ?", id);
                notifyFamily(customerId, "保留床位", "保留床位到期提醒", "老人的保留床位已到期，系统已自动发起退住申请，请尽快联系中心确认续留或办理退住。");
                handled++;
            } else {
                // 预约型锁床 / 已无有效在住周期的到期保留：自动释放锁床
                jdbc.update("UPDATE bed_hold SET status = '已释放', released_by = '系统（到期自动释放）', auto_action = 'AUTO_RELEASE', "
                        + "remark = CONCAT(COALESCE(remark, ''), '；到期未使用/周期已结束，自动释放') WHERE id = ? AND status = '已到期'", id);
                handled++;
            }
        }
        return handled;
    }

    private void notifyFamily(int customerId, String type, String title, String content) {
        List<Integer> userIds = jdbc.queryForList("SELECT user_id FROM family_customer WHERE customer_id = ?", Integer.class, customerId);
        for (Integer uid : userIds) {
            jdbc.update("INSERT INTO notification_record(customer_id, user_id, notify_type, title, content) VALUES(?,?,?,?,?)",
                    customerId, uid, type, title, content);
        }
    }
}
