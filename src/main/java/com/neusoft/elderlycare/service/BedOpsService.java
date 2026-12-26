package com.neusoft.elderlycare.service;

import com.neusoft.elderlycare.entity.Bed;
import com.neusoft.elderlycare.entity.Customer;
import com.neusoft.elderlycare.mapper.BedMapper;
import com.neusoft.elderlycare.util.UserContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 床位状态联动公共服务：被客户入住/调床/退住、故障维修、消毒验收等流程共用
 */
@Service
public class BedOpsService {

    private final BedMapper bedMapper;
    private final JdbcTemplate jdbc;

    public BedOpsService(BedMapper bedMapper, JdbcTemplate jdbc) {
        this.bedMapper = bedMapper;
        this.jdbc = jdbc;
    }

    public boolean isAvailable(Bed bed) {
        return bed != null
                && Integer.valueOf(1).equals(bed.getBedStatus())
                && "NORMAL".equals(bed.getServiceStatus())
                && (bed.getIsActive() == null || bed.getIsActive() == 1);
    }

    public String statusText(Bed bed) {
        if (bed == null) return "";
        return "bed_status=" + bed.getBedStatus() + ",service_status=" + bed.getServiceStatus();
    }

    public void logBedStatus(Integer bedId, String oldStatus, String newStatus, String reason) {
        UserContext.LoginUser user = UserContext.get();
        jdbc.update("INSERT INTO bed_status_log(bed_id, old_status, new_status, reason, operator_id, operator_name) VALUES(?,?,?,?,?,?)",
                bedId, oldStatus, newStatus, reason,
                user == null ? null : user.getId(), user == null ? "系统" : user.getNickname());
    }

    public void createCleaningRecord(Integer bedId, String cleaningType, String remark) {
        jdbc.update("INSERT INTO bed_cleaning_record(bed_id, cleaning_type, method, operator_name, status, remark) VALUES(?,?,?,?, '待执行', ?)",
                bedId, cleaningType, "TERMINAL".equals(cleaningType) ? "终末消毒（含物表、床品、设备）" : "常规清洁消毒",
                UserContext.get() == null ? "系统" : UserContext.get().getNickname(), remark);
    }

    /**
     * 客户退住/换床/删除后释放床位：正常床进入待清洁/待终末消毒，故障床保留故障状态
     */
    public void releaseBedAfterLeaving(Integer bedId, boolean terminal, String reason) {
        if (bedId == null) {
            return;
        }
        Bed bed = bedMapper.selectById(bedId);
        if (bed == null) {
            return;
        }
        String old = statusText(bed);
        bed.setBedStatus(1);
        String service = bed.getServiceStatus();
        boolean normalService = service == null || "NORMAL".equals(service) || "CLEANING".equals(service) || "DISINFECTING".equals(service);
        if (normalService) {
            bed.setServiceStatus(terminal ? "DISINFECTING" : "CLEANING");
            bedMapper.updateById(bed);
            createCleaningRecord(bedId, terminal ? "TERMINAL" : "NORMAL", reason);
        } else {
            bedMapper.updateById(bed);
        }
        logBedStatus(bedId, old, statusText(bed), reason);
    }

    public void finalizeDeparture(Integer customerId, Integer retreatType, Integer bedId) {
        Map<String, Object> row = jdbc.queryForMap("SELECT customer_name AS customerName, isolation_type AS isolationType FROM customer WHERE id = ?", customerId);
        boolean terminal = row.get("isolationType") != null && !String.valueOf(row.get("isolationType")).isBlank();
        String stayStatus = Integer.valueOf(1).equals(retreatType) ? "DEAD" : "DISCHARGED";
        jdbc.update("UPDATE customer SET stay_status = ?, isolation_type = NULL WHERE id = ?", stayStatus, customerId);
        if (bedId != null) {
            releaseBedAfterLeaving(bedId, terminal, "退住审批通过释放床位");
        }
        notifyFamily(customerId, "退住办理", "退住办理完成通知",
                "老人【" + row.get("customerName") + "】的退住申请已审核通过，相关费用请关注账单信息。");
    }

    public void markOutwardStart(Integer customerId, String outType) {
        String stay = ("HOSPITAL".equals(outType) || "MEDICAL".equals(outType)) ? "HOSPITAL" : "OUT";
        jdbc.update("UPDATE customer SET stay_status = ? WHERE id = ?", stay, customerId);
    }

    public void markReturn(Integer customerId) {
        jdbc.update("UPDATE customer SET stay_status = 'IN_RESIDENCE' WHERE id = ?", customerId);
    }

    public void notifyFamily(Integer customerId, String type, String title, String content) {
        List<Integer> userIds = jdbc.queryForList("SELECT user_id FROM family_customer WHERE customer_id = ?", Integer.class, customerId);
        for (Integer userId : userIds) {
            notifyUser(userId, customerId, type, title, content);
        }
    }

    public void notifyUser(Integer userId, Integer customerId, String type, String title, String content) {
        jdbc.update("INSERT INTO notification_record(customer_id, user_id, notify_type, title, content) VALUES(?,?,?,?,?)",
                customerId, userId, type, title, content);
    }
}
