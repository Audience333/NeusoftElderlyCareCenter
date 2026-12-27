package com.neusoft.elderlycare.service;

import com.neusoft.elderlycare.common.BusinessException;
import com.neusoft.elderlycare.common.RowUtil;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 活动排期、报名、签到与服务时长（前台/客服 与 志愿者/活动人员共用）
 */
@Service
public class ActivityService {

    private final JdbcTemplate jdbc;

    public ActivityService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Map<String, Object>> customerOptions() {
        return RowUtil.normalize(jdbc.queryForList(
                "SELECT c.id, c.customer_name AS customerName, c.room_no AS roomNo, b.bed_no AS bedNo " +
                        "FROM customer c LEFT JOIN bed b ON b.id = c.bed_id WHERE c.is_deleted = 0 AND EXISTS (SELECT 1 FROM stay s WHERE s.customer_id = c.id AND s.status IN ('IN_RESIDENCE','OUT','HOSPITAL')) ORDER BY c.id"));
    }

    public List<Map<String, Object>> listActivities() {
        return RowUtil.normalize(jdbc.queryForList(
                "SELECT a.id, a.title, a.activity_time AS activityTime, a.location, a.description, a.notice, a.status, a.create_time AS createTime, " +
                        "(SELECT COUNT(*) FROM activity_signup s WHERE s.activity_id = a.id) AS signupCount " +
                        "FROM activity a WHERE a.is_deleted = 0 ORDER BY a.activity_time ASC"));
    }

    public Map<String, Object> createActivity(Integer userId, Map<String, Object> body) {
        String title = text(body.get("title"));
        String time = text(body.get("activityTime"));
        if (!StringUtils.hasText(title) || !StringUtils.hasText(time)) {
            throw new BusinessException(400, "活动标题和活动时间不能为空");
        }
        jdbc.update("INSERT INTO activity(title, activity_time, location, description, notice, status, create_by) VALUES(?,?,?,?,?,?,?)",
                title, normalizeDateTime(time), text(body.get("location")), text(body.get("description")),
                text(body.get("notice")), StringUtils.hasText(text(body.get("status"))) ? text(body.get("status")) : "报名中", userId);
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        return findActivity(id);
    }

    public Map<String, Object> updateActivity(Integer id, Map<String, Object> body) {
        findActivity(id);
        String title = text(body.get("title"));
        String time = text(body.get("activityTime"));
        if (!StringUtils.hasText(title) || !StringUtils.hasText(time)) {
            throw new BusinessException(400, "活动标题和活动时间不能为空");
        }
        String status = StringUtils.hasText(text(body.get("status"))) ? text(body.get("status")) : "报名中";
        jdbc.update("UPDATE activity SET title=?, activity_time=?, location=?, description=?, notice=?, status=? WHERE id=? AND is_deleted=0",
                title, normalizeDateTime(time), text(body.get("location")), text(body.get("description")), text(body.get("notice")), status, id);
        return findActivity(id);
    }

    public void deleteActivity(Integer id) {
        findActivity(id);
        jdbc.update("UPDATE activity SET is_deleted = 1 WHERE id = ?", id);
    }

    private Map<String, Object> findActivity(Integer id) {
        List<Map<String, Object>> list = RowUtil.normalize(jdbc.queryForList(
                "SELECT a.id, a.title, a.activity_time AS activityTime, a.location, a.description, a.notice, a.status, a.create_time AS createTime, " +
                        "(SELECT COUNT(*) FROM activity_signup s WHERE s.activity_id = a.id) AS signupCount " +
                        "FROM activity a WHERE a.id = ? AND a.is_deleted = 0", id));
        if (list.isEmpty()) {
            throw new BusinessException(404, "活动不存在或已删除");
        }
        return list.get(0);
    }

    public List<Map<String, Object>> listSignups(Integer activityId) {
        findActivity(activityId);
        return RowUtil.normalize(jdbc.queryForList(
                "SELECT s.id, s.activity_id AS activityId, s.customer_id AS customerId, c.customer_name AS customerName, " +
                        "b.bed_no AS bedNo, c.room_no AS roomNo, c.attention AS customerAttention, s.status, s.checkin_time AS checkinTime, " +
                        "s.service_hours AS serviceHours, s.volunteer_id AS volunteerId, vu.nickname AS volunteerName, s.create_time AS createTime, " +
                        "a.notice AS activityNotice, a.activity_time AS activityTime, a.title AS activityTitle " +
                        "FROM activity_signup s JOIN activity a ON a.id = s.activity_id JOIN customer c ON c.id = s.customer_id " +
                        "LEFT JOIN bed b ON b.id = c.bed_id LEFT JOIN `user` vu ON vu.id = s.volunteer_id " +
                        "WHERE s.activity_id = ? ORDER BY s.id DESC", activityId));
    }

    public Map<String, Object> signup(Integer activityId, Integer customerId, Integer volunteerId) {
        if (customerId == null) {
            throw new BusinessException(400, "请选择参与活动的老人");
        }
        findActivity(activityId);
        Integer customerCount = jdbc.queryForObject("SELECT COUNT(*) FROM stay WHERE customer_id = ? AND status IN ('IN_RESIDENCE','OUT','HOSPITAL')", Integer.class, customerId);
        if (customerCount == null || customerCount == 0) {
            throw new BusinessException(404, "客户不存在或已删除");
        }
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM activity_signup WHERE activity_id = ? AND customer_id = ?",
                Integer.class, activityId, customerId);
        if (exists != null && exists > 0) {
            throw new BusinessException(400, "该老人已报名此活动，请勿重复报名");
        }
        jdbc.update("INSERT INTO activity_signup(activity_id, customer_id, volunteer_id, status) VALUES(?,?,?, '已报名')",
                activityId, customerId, volunteerId);
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        return listSignups(activityId).stream().filter(s -> Integer.valueOf(id).equals(s.get("id"))).findFirst().orElse(null);
    }

    public Map<String, Object> checkin(Integer signupId, Integer operatorId, Map<String, Object> body) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT id, activity_id AS activityId, status, volunteer_id AS volunteerId FROM activity_signup WHERE id = ?", signupId);
        if (rows.isEmpty()) {
            throw new BusinessException(404, "报名记录不存在");
        }
        Map<String, Object> row = rows.get(0);
        String status = body != null && body.get("status") != null ? String.valueOf(body.get("status")) : "已签到";
        if (!List.of("已报名", "已签到", "已取消").contains(status)) {
            throw new BusinessException(400, "不支持的签到状态");
        }
        BigDecimal hours = BigDecimal.ZERO;
        if (body != null && body.get("serviceHours") != null && String.valueOf(body.get("serviceHours")).trim().length() > 0) {
            try {
                hours = new BigDecimal(String.valueOf(body.get("serviceHours")).trim());
            } catch (NumberFormatException e) {
                throw new BusinessException(400, "服务时长格式不正确");
            }
            if (hours.compareTo(BigDecimal.ZERO) < 0) {
                throw new BusinessException(400, "服务时长不能为负数");
            }
        }
        Integer volunteerId = row.get("volunteerId") == null ? operatorId : ((Number) row.get("volunteerId")).intValue();
        if ("已签到".equals(status)) {
            jdbc.update("UPDATE activity_signup SET status = ?, checkin_time = NOW(), service_hours = ?, volunteer_id = ? WHERE id = ?",
                    status, hours, volunteerId, signupId);
        } else {
            jdbc.update("UPDATE activity_signup SET status = ?, service_hours = ?, volunteer_id = ? WHERE id = ?",
                    status, hours, volunteerId, signupId);
        }
        Integer activityId = ((Number) row.get("activityId")).intValue();
        return listSignups(activityId).stream().filter(s -> Integer.valueOf(signupId).equals(s.get("id"))).findFirst().orElse(null);
    }

    public void removeSignup(Integer signupId) {
        int affected = jdbc.update("DELETE FROM activity_signup WHERE id = ?", signupId);
        if (affected == 0) {
            throw new BusinessException(404, "报名记录不存在");
        }
    }

    public Map<String, Object> volunteerServiceHours(Integer volunteerId) {
        List<Map<String, Object>> list = RowUtil.normalize(jdbc.queryForList(
                "SELECT s.id, a.title AS activityTitle, a.activity_time AS activityTime, c.customer_name AS customerName, " +
                        "b.bed_no AS bedNo, s.status, s.checkin_time AS checkinTime, s.service_hours AS serviceHours " +
                        "FROM activity_signup s JOIN activity a ON a.id = s.activity_id JOIN customer c ON c.id = s.customer_id " +
                        "LEFT JOIN bed b ON b.id = c.bed_id WHERE s.volunteer_id = ? AND s.status = '已签到' ORDER BY s.checkin_time DESC", volunteerId));
        BigDecimal total = BigDecimal.ZERO;
        for (Map<String, Object> item : list) {
            total = total.add(RowUtil.decimal(item.get("serviceHours")));
        }
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("totalHours", total);
        result.put("records", list);
        return result;
    }

    private String text(Object v) {
        return v == null ? null : String.valueOf(v).trim();
    }

    private String normalizeDateTime(String value) {
        String v = value.trim().replace('T', ' ');
        if (v.length() == 16) {
            v = v + ":00";
        }
        return v;
    }
}
