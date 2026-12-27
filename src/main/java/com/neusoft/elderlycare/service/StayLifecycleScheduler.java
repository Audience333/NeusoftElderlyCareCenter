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
            medicalOrderService.generateDueSchedules();
            if (activated + outwardExecuted + backdownExecuted + holdsExpired > 0) {
                log.info("生效日调度完成：预约激活 {}，外出生效 {}，退住/保留生效 {}，保留到期 {}，失败 {}", activated, outwardExecuted, backdownExecuted, holdsExpired, errors);
            }
        } catch (Exception e) {
            log.error("生效日调度任务异常: {}", e.getMessage(), e);
        }
    }
}
