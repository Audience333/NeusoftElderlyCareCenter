package com.neusoft.elderlycare.service;

import com.neusoft.elderlycare.common.BusinessException;
import com.neusoft.elderlycare.common.RowUtil;
import com.neusoft.elderlycare.util.UserContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 院长/运营主管：经营看板、异常事件与退费审批
 */
@Service
public class DirectorService {

    private final JdbcTemplate jdbc;

    public DirectorService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<String, Object> dashboard() {
        Map<String, Object> result = new LinkedHashMap<>();

        Map<String, Object> bed = jdbc.queryForMap(
                "SELECT COUNT(*) AS total, COALESCE(SUM(bed_status = 1),0) AS free, COALESCE(SUM(bed_status = 2),0) AS occupied, " +
                        "COALESCE(SUM(bed_status = 3),0) AS outCount FROM bed");
        long total = ((Number) bed.get("total")).longValue();
        long occupied = ((Number) bed.get("occupied")).longValue();
        bed.put("occupancyRate", total == 0 ? 0 : BigDecimal.valueOf(occupied * 100.0 / total).setScale(1, RoundingMode.HALF_UP));
        result.put("beds", bed);

        Map<String, Object> customer = jdbc.queryForMap(
                "SELECT COUNT(*) AS total, COALESCE(SUM(level_id IS NOT NULL),0) AS nursing, COALESCE(SUM(level_id IS NULL),0) AS selfCare " +
                        "FROM customer WHERE is_deleted = 0");
        result.put("customers", customer);

        result.put("levelDistribution", RowUtil.normalize(jdbc.queryForList(
                "SELECT COALESCE(l.level_name, '未设置') AS levelName, COUNT(c.id) AS count " +
                        "FROM customer c LEFT JOIN nurselevel l ON l.id = c.level_id WHERE c.is_deleted = 0 GROUP BY l.id, l.level_name ORDER BY count DESC")));

        Map<String, Object> month = new LinkedHashMap<>();
        month.put("checkin", count("SELECT COUNT(*) FROM customer WHERE is_deleted = 0 AND DATE_FORMAT(checkin_date, '%Y-%m') = DATE_FORMAT(CURDATE(), '%Y-%m')"));
        month.put("checkout", count("SELECT COUNT(*) FROM backdown WHERE is_deleted = 0 AND auditstatus = 1 AND DATE_FORMAT(retreattime, '%Y-%m') = DATE_FORMAT(CURDATE(), '%Y-%m')"));
        month.put("outward", count("SELECT COUNT(*) FROM outward WHERE is_deleted = 0 AND auditstatus = 1 AND DATE_FORMAT(outgoingtime, '%Y-%m') = DATE_FORMAT(CURDATE(), '%Y-%m')"));
        month.put("records", count("SELECT COUNT(*) FROM nurserecord WHERE is_deleted = 0 AND DATE_FORMAT(nursing_time, '%Y-%m') = DATE_FORMAT(CURDATE(), '%Y-%m')"));
        month.put("paidAmount", jdbc.queryForObject("SELECT COALESCE(SUM(amount),0) FROM finance_payment WHERE DATE_FORMAT(pay_time, '%Y-%m') = DATE_FORMAT(CURDATE(), '%Y-%m')", BigDecimal.class));
        result.put("month", month);

        Map<String, Object> pending = new LinkedHashMap<>();
        pending.put("outward", count("SELECT COUNT(*) FROM outward WHERE is_deleted = 0 AND auditstatus = 0"));
        pending.put("backdown", count("SELECT COUNT(*) FROM backdown WHERE is_deleted = 0 AND auditstatus = 0"));
        pending.put("events", count("SELECT COUNT(*) FROM nurse_event WHERE is_deleted = 0 AND status = '待处理'"));
        pending.put("refunds", count("SELECT COUNT(*) FROM finance_refund WHERE status = '待审批'"));
        pending.put("tickets", count("SELECT COUNT(*) FROM service_ticket WHERE status IN ('待处理','处理中')"));
        pending.put("familyRequests", count("SELECT COUNT(*) FROM family_request WHERE status = '待处理'"));
        pending.put("recordsAudit", count("SELECT COUNT(*) FROM nurserecord WHERE is_deleted = 0 AND COALESCE(audit_status,0) = 0"));
        result.put("pending", pending);

        Map<String, Object> finance = new LinkedHashMap<>();
        finance.put("receivable", jdbc.queryForObject(
                "SELECT COALESCE(SUM(amount - paid_amount),0) FROM finance_bill WHERE is_deleted = 0 AND status IN ('未支付','部分支付')", BigDecimal.class));
        finance.put("overdueBills", count("SELECT COUNT(*) FROM finance_bill WHERE is_deleted = 0 AND status IN ('未支付','部分支付') AND due_date < CURDATE()"));
        finance.put("arrearsItems", count("SELECT COUNT(*) FROM customernurseitem cni JOIN customer c ON c.id = cni.custormer_id " +
                "WHERE (cni.is_deleted IS NULL OR cni.is_deleted = 0) AND c.is_deleted = 0 AND cni.nurse_number <= 0"));
        result.put("finance", finance);

        result.put("expiringContracts", count("SELECT COUNT(*) FROM customer WHERE is_deleted = 0 AND expiration_date BETWEEN CURDATE() AND DATE_ADD(CURDATE(), INTERVAL 30 DAY)"));
        result.put("expiringList", RowUtil.normalize(jdbc.queryForList(
                "SELECT c.id AS customerId, c.customer_name AS customerName, c.room_no AS roomNo, b.bed_no AS bedNo, c.expiration_date AS expirationDate, " +
                        "DATEDIFF(c.expiration_date, CURDATE()) AS daysLeft FROM customer c LEFT JOIN bed b ON b.id = c.bed_id " +
                        "WHERE c.is_deleted = 0 AND c.expiration_date BETWEEN CURDATE() AND DATE_ADD(CURDATE(), INTERVAL 30 DAY) ORDER BY c.expiration_date ASC LIMIT 10")));

        result.put("recentEvents", RowUtil.normalize(jdbc.queryForList(
                "SELECT ne.id, c.customer_name AS customerName, ne.event_type AS eventType, ne.severity, ne.description, ne.status, ne.create_time AS createTime " +
                        "FROM nurse_event ne JOIN customer c ON c.id = ne.customer_id WHERE ne.is_deleted = 0 ORDER BY ne.id DESC LIMIT 5")));
        result.put("recentTickets", RowUtil.normalize(jdbc.queryForList(
                "SELECT t.id, c.customer_name AS customerName, t.type, t.title, t.priority, t.status, t.create_time AS createTime " +
                        "FROM service_ticket t LEFT JOIN customer c ON c.id = t.customer_id ORDER BY t.id DESC LIMIT 5")));

        List<Map<String, Object>> trends = new ArrayList<>();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("yyyy-MM");
        YearMonth nowMonth = YearMonth.now();
        for (int i = 5; i >= 0; i--) {
            YearMonth ym = nowMonth.minusMonths(i);
            String key = ym.format(fmt);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("month", key);
            row.put("checkins", jdbc.queryForObject("SELECT COUNT(*) FROM customer WHERE is_deleted = 0 AND DATE_FORMAT(checkin_date, '%Y-%m') = ?", Integer.class, key));
            row.put("checkouts", jdbc.queryForObject("SELECT COUNT(*) FROM backdown WHERE is_deleted = 0 AND auditstatus = 1 AND DATE_FORMAT(retreattime, '%Y-%m') = ?", Integer.class, key));
            row.put("outwards", jdbc.queryForObject("SELECT COUNT(*) FROM outward WHERE is_deleted = 0 AND auditstatus = 1 AND DATE_FORMAT(outgoingtime, '%Y-%m') = ?", Integer.class, key));
            trends.add(row);
        }
        result.put("trends", trends);
        return result;
    }

    private Integer count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }

    public List<Map<String, Object>> listEvents(String status) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT ne.id, ne.customer_id AS customerId, c.customer_name AS customerName, c.room_no AS roomNo, ne.event_type AS eventType, " +
                        "ne.severity, ne.description, ne.status, ne.handler_id AS handlerId, hu.nickname AS handlerName, ne.handle_result AS handleResult, " +
                        "ne.create_time AS createTime, ne.handle_time AS handleTime, cu.nickname AS creatorName, ne.audit_by AS auditBy, ne.audit_time AS auditTime " +
                        "FROM nurse_event ne JOIN customer c ON c.id = ne.customer_id LEFT JOIN `user` hu ON hu.id = ne.handler_id " +
                        "LEFT JOIN `user` cu ON cu.id = ne.create_by WHERE ne.is_deleted = 0 ");
        if (StringUtils.hasText(status)) {
            sql.append(" AND ne.status = ? ");
            args.add(status.trim());
        }
        sql.append(" ORDER BY ne.id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> auditEvent(Integer id, Map<String, Object> body) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT id, status FROM nurse_event WHERE id = ? AND is_deleted = 0", id);
        if (rows.isEmpty()) {
            throw new BusinessException(404, "异常事件不存在");
        }
        String status = body.get("status") == null ? "已关闭" : String.valueOf(body.get("status"));
        if (!List.of("处理中", "已处理", "已关闭").contains(status)) {
            throw new BusinessException(400, "不支持的审核状态");
        }
        UserContext.LoginUser user = UserContext.require();
        jdbc.update("UPDATE nurse_event SET status = ?, audit_by = ?, audit_time = NOW() WHERE id = ?", status, user.getNickname(), id);
        return listEvents(null).stream().filter(e -> Integer.valueOf(id).equals(e.get("id"))).findFirst().orElse(null);
    }

    public List<Map<String, Object>> listRefunds(String status) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT r.id, r.bill_id AS billId, c.customer_name AS customerName, fb.bill_type AS billType, fb.period, r.amount, r.reason, r.status, " +
                        "r.apply_time AS applyTime, au.nickname AS applyByName, r.audit_by AS auditBy, r.audit_time AS auditTime, r.audit_remark AS auditRemark " +
                        "FROM finance_refund r JOIN finance_bill fb ON fb.id = r.bill_id JOIN customer c ON c.id = r.customer_id " +
                        "LEFT JOIN `user` au ON au.id = r.apply_by WHERE 1=1 ");
        if (StringUtils.hasText(status)) {
            sql.append(" AND r.status = ? ");
            args.add(status.trim());
        }
        sql.append(" ORDER BY r.id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    @Transactional
    public Map<String, Object> auditRefund(Integer id, Map<String, Object> body) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM finance_refund WHERE id = ?", id);
        if (rows.isEmpty()) {
            throw new BusinessException(404, "退款申请不存在");
        }
        Map<String, Object> refund = rows.get(0);
        if (!"待审批".equals(String.valueOf(refund.get("status")))) {
            throw new BusinessException(400, "该退款申请已审批，不能重复审批");
        }
        Integer auditStatus = body.get("auditStatus") == null ? null : Integer.valueOf(String.valueOf(body.get("auditStatus")));
        if (auditStatus == null || (auditStatus != 1 && auditStatus != 2)) {
            throw new BusinessException(400, "审批结果只能为通过(1)或拒绝(2)");
        }
        String status = auditStatus == 1 ? "已通过" : "已拒绝";
        UserContext.LoginUser user = UserContext.require();
        jdbc.update("UPDATE finance_refund SET status = ?, audit_by = ?, audit_time = NOW(), audit_remark = ? WHERE id = ?",
                status, user.getNickname(), body.get("auditRemark") == null ? null : String.valueOf(body.get("auditRemark")), id);
        if (auditStatus == 1) {
            Integer billId = ((Number) refund.get("bill_id")).intValue();
            BigDecimal refundAmount = RowUtil.decimal(refund.get("amount"));
            Map<String, Object> bill = jdbc.queryForMap("SELECT paid_amount, amount FROM finance_bill WHERE id = ?", billId);
            BigDecimal newPaid = RowUtil.decimal(bill.get("paid_amount")).subtract(refundAmount).max(BigDecimal.ZERO);
            String newStatus = newPaid.compareTo(BigDecimal.ZERO) <= 0 ? "已退款" : "部分支付";
            jdbc.update("UPDATE finance_bill SET paid_amount = ?, status = ?, update_time = NOW() WHERE id = ?", newPaid, newStatus, billId);
        }
        return listRefunds(null).stream().filter(r -> Integer.valueOf(id).equals(r.get("id"))).findFirst().orElse(null);
    }
}
