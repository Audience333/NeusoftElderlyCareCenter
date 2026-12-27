package com.neusoft.elderlycare.service;

import com.neusoft.elderlycare.entity.Bed;
import com.neusoft.elderlycare.util.UserContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 床位状态联动公共服务（兼容层）：可用性判定与释放统一委托给 BedStateService。
 */
@Service
public class BedOpsService {

    private final JdbcTemplate jdbc;
    private final BedStateService bedStateService;

    public BedOpsService(JdbcTemplate jdbc, BedStateService bedStateService) {
        this.jdbc = jdbc;
        this.bedStateService = bedStateService;
    }

    public boolean isAvailable(Bed bed) {
        return bedStateService.isAvailable(bed);
    }

    public String statusText(Bed bed) {
        if (bed == null) return "";
        return "bed_status=" + bed.getBedStatus() + ",service_status=" + bed.getServiceStatus();
    }

    public void logBedStatus(Integer bedId, String oldStatus, String newStatus, String reason) {
        bedStateService.logBedStatus(bedId, oldStatus, newStatus, reason);
    }

    public void createCleaningRecord(Integer bedId, String cleaningType, String remark) {
        jdbc.update("INSERT INTO bed_cleaning_record(bed_id, cleaning_type, method, operator_name, status, remark) VALUES(?,?,?,?, '待执行', ?)",
                bedId, cleaningType, "TERMINAL".equals(cleaningType) ? "终末消毒（含物表、床品、设备）" : "常规清洁消毒",
                bedStateService.operatorName(), remark);
    }

    /** 释放床位：expectedStayId 必须与床当前占用周期一致 */
    public void releaseBedAfterLeaving(Integer bedId, Long expectedStayId, boolean terminal, String reason) {
        bedStateService.release(bedId, expectedStayId, terminal, reason);
    }

    public void notifyFamily(Integer customerId, String type, String title, String content) {
        List<Integer> userIds = jdbc.queryForList("SELECT user_id FROM family_customer WHERE customer_id = ?", Integer.class, customerId);
        for (Integer userId : userIds) {
            jdbc.update("INSERT INTO notification_record(customer_id, user_id, notify_type, title, content) VALUES(?,?,?,?,?)",
                    customerId, userId, type, title, content);
        }
    }

    public void notifyUser(Integer userId, Integer customerId, String type, String title, String content) {
        jdbc.update("INSERT INTO notification_record(customer_id, user_id, notify_type, title, content) VALUES(?,?,?,?,?)",
                customerId, userId, type, title, content);
    }
}
