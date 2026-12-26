package com.neusoft.elderlycare.service;

import com.neusoft.elderlycare.common.RowUtil;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 质量/审计/感控员：只读查看操作日志、护理记录、审批记录、异常事件，并导出审计报表（角色 11）
 */
@Service
public class AuditService {

    private final JdbcTemplate jdbc;

    public AuditService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Map<String, Object>> logs(String keyword, String module, String method, String startDate, String endDate) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT id, user_id AS userId, username, nickname, role_id AS roleId, role_name AS roleName, method, path, module, " +
                        "query_string AS queryString, status, ip, create_time AS createTime FROM operation_log WHERE 1=1 ");
        if (StringUtils.hasText(keyword)) {
            sql.append(" AND (username LIKE ? OR nickname LIKE ? OR path LIKE ?) ");
            String kw = "%" + keyword.trim() + "%";
            args.add(kw); args.add(kw); args.add(kw);
        }
        if (StringUtils.hasText(module)) { sql.append(" AND module = ? "); args.add(module.trim()); }
        if (StringUtils.hasText(method)) { sql.append(" AND method = ? "); args.add(method.trim().toUpperCase()); }
        if (StringUtils.hasText(startDate)) { sql.append(" AND create_time >= CONCAT(?, ' 00:00:00') "); args.add(startDate.trim()); }
        if (StringUtils.hasText(endDate)) { sql.append(" AND create_time <= CONCAT(?, ' 23:59:59') "); args.add(endDate.trim()); }
        sql.append(" ORDER BY id DESC LIMIT 500");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public List<Map<String, Object>> nurseRecords(String customerName, Integer auditStatus) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT nr.id, nr.is_deleted AS isDeleted, nr.customer_id AS customerId, c.customer_name AS customerName, c.room_no AS roomNo, " +
                        "nc.nursing_name AS itemName, nr.nursing_time AS nursingTime, nr.nursing_content AS nursingContent, nr.nursing_count AS nursingCount, " +
                        "u.nickname AS userName, COALESCE(nr.audit_status,0) AS auditStatus, nr.audit_by AS auditBy, nr.audit_time AS auditTime, nr.audit_remark AS auditRemark " +
                        "FROM nurserecord nr JOIN customer c ON c.id = nr.customer_id LEFT JOIN nursecontent nc ON nc.id = nr.item_id " +
                        "LEFT JOIN `user` u ON u.id = nr.user_id WHERE 1=1 ");
        if (StringUtils.hasText(customerName)) { sql.append(" AND c.customer_name LIKE ? "); args.add("%" + customerName.trim() + "%"); }
        if (auditStatus != null) { sql.append(" AND COALESCE(nr.audit_status,0) = ? "); args.add(auditStatus); }
        sql.append(" ORDER BY nr.nursing_time DESC, nr.id DESC LIMIT 500");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public List<Map<String, Object>> events(String status) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT ne.id, c.customer_name AS customerName, c.room_no AS roomNo, ne.event_type AS eventType, ne.severity, ne.description, ne.status, " +
                        "cu.nickname AS creatorName, hu.nickname AS handlerName, ne.handle_result AS handleResult, ne.create_time AS createTime, " +
                        "ne.handle_time AS handleTime, ne.audit_by AS auditBy, ne.audit_time AS auditTime FROM nurse_event ne JOIN customer c ON c.id = ne.customer_id " +
                        "LEFT JOIN `user` cu ON cu.id = ne.create_by LEFT JOIN `user` hu ON hu.id = ne.handler_id WHERE ne.is_deleted = 0 ");
        if (StringUtils.hasText(status)) { sql.append(" AND ne.status = ? "); args.add(status.trim()); }
        sql.append(" ORDER BY ne.id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public List<Map<String, Object>> approvals() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : RowUtil.normalize(jdbc.queryForList(
                "SELECT b.id AS businessId, c.customer_name AS customerName, b.retreattype AS retreatType, b.retreatreason AS reason, " +
                        "b.auditstatus AS auditStatus, b.auditperson AS auditPerson, b.audittime AS auditTime, b.retreattime AS businessTime " +
                        "FROM backdown b JOIN customer c ON c.id = b.customer_id WHERE b.is_deleted = 0 ORDER BY b.id DESC"))) {
            row.put("approvalType", "退住申请");
            row.put("summary", "退住类型：" + row.get("retreatType") + "，原因：" + row.get("reason"));
            result.add(row);
        }
        for (Map<String, Object> row : RowUtil.normalize(jdbc.queryForList(
                "SELECT o.id AS businessId, c.customer_name AS customerName, o.outgoingreason AS reason, o.auditstatus AS auditStatus, " +
                        "o.auditperson AS auditPerson, o.audittime AS auditTime, o.outgoingtime AS businessTime " +
                        "FROM outward o JOIN customer c ON c.id = o.customer_id WHERE o.is_deleted = 0 ORDER BY o.id DESC"))) {
            row.put("approvalType", "外出申请");
            row.put("summary", "外出事由：" + row.get("reason"));
            result.add(row);
        }
        for (Map<String, Object> row : RowUtil.normalize(jdbc.queryForList(
                "SELECT r.id AS businessId, c.customer_name AS customerName, r.amount, r.reason, r.status, r.apply_time AS applyTime, " +
                        "r.audit_by AS auditPerson, r.audit_time AS auditTime, r.audit_remark AS auditRemark, fb.bill_type AS billType " +
                        "FROM finance_refund r JOIN finance_bill fb ON fb.id = r.bill_id JOIN customer c ON c.id = r.customer_id ORDER BY r.id DESC"))) {
            row.put("approvalType", "退费申请");
            row.put("summary", "退费金额：" + row.get("amount") + "，原因：" + row.get("reason"));
            row.put("auditStatusText", row.get("status"));
            result.add(row);
        }
        return result;
    }

    public byte[] exportLogsCsv(String keyword, String module, String method, String startDate, String endDate) {
        StringBuilder sb = new StringBuilder();
        sb.append("ID,操作时间,操作人账号,操作人姓名,角色,请求方式,接口路径,模块,状态码,IP\n");
        for (Map<String, Object> row : logs(keyword, module, method, startDate, endDate)) {
            sb.append(csv(row.get("id"))).append(',').append(csv(row.get("createTime"))).append(',')
                    .append(csv(row.get("username"))).append(',').append(csv(row.get("nickname"))).append(',')
                    .append(csv(row.get("roleName"))).append(',').append(csv(row.get("method"))).append(',')
                    .append(csv(row.get("path"))).append(',').append(csv(row.get("module"))).append(',')
                    .append(csv(row.get("status"))).append(',').append(csv(row.get("ip"))).append('\n');
        }
        return ("\uFEFF" + sb).getBytes(StandardCharsets.UTF_8);
    }

    public byte[] exportNurseRecordsCsv(String customerName, Integer auditStatus) {
        StringBuilder sb = new StringBuilder();
        sb.append("ID,客户姓名,房间号,护理项目,护理时间,护理内容,数量,护理人员,审核状态,审核人,审核时间,审核意见,是否已移除\n");
        for (Map<String, Object> row : nurseRecords(customerName, auditStatus)) {
            sb.append(csv(row.get("id"))).append(',').append(csv(row.get("customerName"))).append(',')
                    .append(csv(row.get("roomNo"))).append(',').append(csv(row.get("itemName"))).append(',')
                    .append(csv(row.get("nursingTime"))).append(',').append(csv(row.get("nursingContent"))).append(',')
                    .append(csv(row.get("nursingCount"))).append(',').append(csv(row.get("userName"))).append(',')
                    .append(csv(auditStatusText(row.get("auditStatus")))).append(',').append(csv(row.get("auditBy"))).append(',')
                    .append(csv(row.get("auditTime"))).append(',').append(csv(row.get("auditRemark"))).append(',')
                    .append(Integer.valueOf(1).equals(row.get("isDeleted")) ? "是" : "否").append('\n');
        }
        return ("\uFEFF" + sb).getBytes(StandardCharsets.UTF_8);
    }

    private String auditStatusText(Object status) {
        if (status instanceof Number n) {
            return switch (n.intValue()) {
                case 1 -> "通过";
                case 2 -> "退回";
                default -> "待审核";
            };
        }
        return String.valueOf(status);
    }

    private String csv(Object value) {
        if (value == null) return "";
        String s = String.valueOf(value).replace("\"", "\"\"");
        if (s.contains(",") || s.contains("\n") || s.contains("\r")) {
            return "\"" + s + "\"";
        }
        return s;
    }
}
