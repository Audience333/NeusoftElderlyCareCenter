package com.neusoft.elderlycare.service;

import com.neusoft.elderlycare.common.BusinessException;
import com.neusoft.elderlycare.common.RowUtil;
import com.neusoft.elderlycare.util.UserContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 前台/客服工作台：客户基本资料（脱敏）、探视登记、服务工单、家属申请处理
 */
@Service
public class ReceptionService {

    private final JdbcTemplate jdbc;
    private final ActivityService activityService;

    public ReceptionService(JdbcTemplate jdbc, ActivityService activityService) {
        this.jdbc = jdbc;
        this.activityService = activityService;
    }

    public List<Map<String, Object>> customers(String name) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT c.id, c.customer_name AS customerName, c.customer_age AS customerAge, c.customer_sex AS customerSex, " +
                        "CONCAT(LEFT(c.idcard, 6), '********', RIGHT(c.idcard, 4)) AS idcardMasked, c.room_no AS roomNo, " +
                        "b.bed_no AS bedNo, c.building_no AS buildingNo, c.checkin_date AS checkinDate, c.expiration_date AS expirationDate, " +
                        "c.contact_tel AS contactTel, c.family_member AS familyMember " +
                        "FROM customer c JOIN stay s ON s.customer_id = c.id AND s.status IN ('IN_RESIDENCE','OUT','HOSPITAL') LEFT JOIN bed b ON b.id = s.current_bed_id WHERE c.is_deleted = 0 ");
        if (StringUtils.hasText(name)) {
            sql.append(" AND c.customer_name LIKE ? ");
            args.add("%" + name.trim() + "%");
        }
        sql.append(" ORDER BY c.id ASC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    // ===================== 探视登记 =====================

    public List<Map<String, Object>> listVisits(String customerName, String status) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT v.id, v.customer_id AS customerId, c.customer_name AS customerName, c.room_no AS roomNo, b.bed_no AS bedNo, " +
                        "v.visitor_name AS visitorName, v.visitor_phone AS visitorPhone, v.relation, v.visit_time AS visitTime, " +
                        "v.purpose, v.status, v.remark, v.create_time AS createTime, v.handle_time AS handleTime " +
                        "FROM visit_record v JOIN customer c ON c.id = v.customer_id LEFT JOIN bed b ON b.id = c.bed_id WHERE 1=1 ");
        if (StringUtils.hasText(customerName)) {
            sql.append(" AND c.customer_name LIKE ? ");
            args.add("%" + customerName.trim() + "%");
        }
        if (StringUtils.hasText(status)) {
            sql.append(" AND v.status = ? ");
            args.add(status.trim());
        }
        sql.append(" ORDER BY v.visit_time DESC, v.id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> createVisit(Integer userId, Map<String, Object> body) {
        Integer customerId = toInt(body.get("customerId"));
        if (customerId == null) {
            throw new BusinessException(400, "请选择探视客户");
        }
        checkCustomer(customerId);
        Integer restricted = jdbc.queryForObject(
                "SELECT COUNT(*) FROM visit_restriction WHERE customer_id = ? AND status = '生效中' AND (end_date IS NULL OR end_date >= CURDATE())",
                Integer.class, customerId);
        if (restricted != null && restricted > 0) {
            throw new BusinessException(400, "该客户当前处于探视限制期，暂不能预约探视");
        }
        String visitorName = text(body.get("visitorName"));
        String visitTime = text(body.get("visitTime"));
        if (!StringUtils.hasText(visitorName) || !StringUtils.hasText(visitTime)) {
            throw new BusinessException(400, "探视人和探视时间不能为空");
        }
        jdbc.update("INSERT INTO visit_record(customer_id, visitor_name, visitor_phone, relation, visit_time, purpose, status, remark, create_by) VALUES(?,?,?,?,?,?,?,?,?)",
                customerId, visitorName, text(body.get("visitorPhone")), text(body.get("relation")), normalizeDateTime(visitTime),
                text(body.get("purpose")), "已预约", text(body.get("remark")), userId);
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        return findVisit(id);
    }

    public Map<String, Object> updateVisit(Integer id, Map<String, Object> body) {
        findVisit(id);
        String status = text(body.get("status"));
        if (!List.of("已预约", "已到访", "已完成", "已取消").contains(status)) {
            throw new BusinessException(400, "不支持的探视状态");
        }
        String remark = body.containsKey("remark") ? text(body.get("remark")) : null;
        if (body.containsKey("remark")) {
            jdbc.update("UPDATE visit_record SET status = ?, remark = ?, handle_time = NOW() WHERE id = ?", status, remark, id);
        } else {
            jdbc.update("UPDATE visit_record SET status = ?, handle_time = NOW() WHERE id = ?", status, id);
        }
        return findVisit(id);
    }

    private Map<String, Object> findVisit(Integer id) {
        List<Map<String, Object>> list = RowUtil.normalize(jdbc.queryForList(
                "SELECT v.id, v.customer_id AS customerId, c.customer_name AS customerName, c.room_no AS roomNo, b.bed_no AS bedNo, " +
                        "v.visitor_name AS visitorName, v.visitor_phone AS visitorPhone, v.relation, v.visit_time AS visitTime, v.purpose, v.status, " +
                        "v.remark, v.create_time AS createTime, v.handle_time AS handleTime FROM visit_record v JOIN customer c ON c.id = v.customer_id " +
                        "LEFT JOIN bed b ON b.id = c.bed_id WHERE v.id = ?", id));
        if (list.isEmpty()) {
            throw new BusinessException(404, "探视记录不存在");
        }
        return list.get(0);
    }

    // ===================== 服务工单/投诉/呼叫 =====================

    public List<Map<String, Object>> listTickets(String status, String type, String customerName) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT t.id, t.customer_id AS customerId, c.customer_name AS customerName, t.type, t.title, t.content, t.priority, t.status, " +
                        "t.source, t.create_by AS createBy, t.handler, t.handle_result AS handleResult, t.create_time AS createTime, t.handle_time AS handleTime " +
                        "FROM service_ticket t LEFT JOIN customer c ON c.id = t.customer_id WHERE 1=1 ");
        if (StringUtils.hasText(status)) {
            sql.append(" AND t.status = ? ");
            args.add(status.trim());
        }
        if (StringUtils.hasText(type)) {
            sql.append(" AND t.type = ? ");
            args.add(type.trim());
        }
        if (StringUtils.hasText(customerName)) {
            sql.append(" AND c.customer_name LIKE ? ");
            args.add("%" + customerName.trim() + "%");
        }
        sql.append(" ORDER BY CASE t.priority WHEN '紧急' THEN 0 WHEN '重要' THEN 1 ELSE 2 END, t.id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> createTicket(Integer userId, Map<String, Object> body) {
        Integer customerId = toInt(body.get("customerId"));
        if (customerId != null) {
            checkCustomer(customerId);
        }
        String type = text(body.get("type"));
        if (!List.of("投诉", "建议", "评价", "呼叫", "工单").contains(type)) {
            throw new BusinessException(400, "请选择正确的工单类型");
        }
        String title = text(body.get("title"));
        if (!StringUtils.hasText(title)) {
            throw new BusinessException(400, "工单标题不能为空");
        }
        String priority = StringUtils.hasText(text(body.get("priority"))) ? text(body.get("priority")) : "普通";
        jdbc.update("INSERT INTO service_ticket(customer_id, type, title, content, priority, status, source, create_by) VALUES(?,?,?,?,?, '待处理', '前台', ?)",
                customerId, type, title, text(body.get("content")), priority, userId);
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        return findTicket(id);
    }

    public Map<String, Object> updateTicket(Integer userId, Integer id, Map<String, Object> body) {
        findTicket(id);
        String status = text(body.get("status"));
        if (!List.of("待处理", "处理中", "已完成", "已关闭").contains(status)) {
            throw new BusinessException(400, "不支持的工单状态");
        }
        UserContext.LoginUser user = UserContext.require();
        String handler = StringUtils.hasText(text(body.get("handler"))) ? text(body.get("handler")) : user.getNickname();
        String result = body.containsKey("handleResult") ? text(body.get("handleResult")) : null;
        jdbc.update("UPDATE service_ticket SET status = ?, handler = ?, handle_result = COALESCE(?, handle_result), handle_time = NOW() WHERE id = ?",
                status, handler, result, id);
        return findTicket(id);
    }

    private Map<String, Object> findTicket(Integer id) {
        List<Map<String, Object>> list = RowUtil.normalize(jdbc.queryForList(
                "SELECT t.id, t.customer_id AS customerId, c.customer_name AS customerName, t.type, t.title, t.content, t.priority, t.status, " +
                        "t.source, t.handler, t.handle_result AS handleResult, t.create_time AS createTime, t.handle_time AS handleTime " +
                        "FROM service_ticket t LEFT JOIN customer c ON c.id = t.customer_id WHERE t.id = ?", id));
        if (list.isEmpty()) {
            throw new BusinessException(404, "服务工单不存在");
        }
        return list.get(0);
    }

    // ===================== 家属申请意向处理 =====================

    public List<Map<String, Object>> listFamilyRequests(String status) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT fr.id, fr.customer_id AS customerId, c.customer_name AS customerName, c.room_no AS roomNo, " +
                        "fr.request_type AS requestType, fr.content, fr.expect_time AS expectTime, fr.status, fr.handle_remark AS handleRemark, " +
                        "fr.handler, fr.handle_time AS handleTime, fr.create_time AS createTime, fu.nickname AS submitter " +
                        "FROM family_request fr JOIN customer c ON c.id = fr.customer_id LEFT JOIN `user` fu ON fu.id = fr.user_id WHERE 1=1 ");
        if (StringUtils.hasText(status)) {
            sql.append(" AND fr.status = ? ");
            args.add(status.trim());
        }
        sql.append(" ORDER BY fr.id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> handleFamilyRequest(Integer id, Map<String, Object> body) {
        String status = text(body.get("status"));
        if (!List.of("待处理", "已联系", "已完成", "已取消").contains(status)) {
            throw new BusinessException(400, "不支持的申请处理状态");
        }
        UserContext.LoginUser user = UserContext.require();
        int affected = jdbc.update("UPDATE family_request SET status = ?, handle_remark = ?, handler = ?, handle_time = NOW() WHERE id = ?",
                status, text(body.get("handleRemark")), user.getNickname(), id);
        if (affected == 0) {
            throw new BusinessException(404, "家属申请不存在");
        }
        return listFamilyRequests(null).stream().filter(r -> Integer.valueOf(id).equals(r.get("id"))).findFirst().orElse(null);
    }

    public List<Map<String, Object>> activities() {
        return activityService.listActivities();
    }

    private void checkCustomer(Integer customerId) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM customer c JOIN stay s ON s.customer_id = c.id AND s.status IN ('IN_RESIDENCE','OUT','HOSPITAL') WHERE c.id = ? AND c.is_deleted = 0", Integer.class, customerId);
        if (count == null || count == 0) {
            throw new BusinessException(404, "客户不存在或当前不在住");
        }
    }

    private String text(Object v) {
        return v == null ? null : String.valueOf(v).trim();
    }

    private Integer toInt(Object v) {
        if (v == null || String.valueOf(v).isBlank()) return null;
        if (v instanceof Number n) return n.intValue();
        try {
            return Integer.parseInt(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            throw new BusinessException(400, "参数格式不正确");
        }
    }

    private String normalizeDateTime(String value) {
        String v = value.trim().replace('T', ' ');
        if (v.length() == 16) {
            v = v + ":00";
        }
        return v;
    }
}
