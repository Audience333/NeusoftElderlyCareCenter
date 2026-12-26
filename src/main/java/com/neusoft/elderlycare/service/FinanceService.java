package com.neusoft.elderlycare.service;

import com.neusoft.elderlycare.common.BusinessException;
import com.neusoft.elderlycare.common.RowUtil;
import com.neusoft.elderlycare.util.UserContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 财务/收费员：账单、收款、批量生成、退款申请、对账汇总（角色 8）
 */
@Service
public class FinanceService {

    private final JdbcTemplate jdbc;

    public FinanceService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Map<String, Object>> bills(String customerName, String status, String billType) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT fb.id, fb.customer_id AS customerId, c.customer_name AS customerName, c.room_no AS roomNo, b.bed_no AS bedNo, " +
                        "fb.bill_type AS billType, fb.amount, fb.paid_amount AS paidAmount, fb.status, fb.period, fb.due_date AS dueDate, " +
                        "fb.invoice_no AS invoiceNo, fb.remark, fb.create_time AS createTime, fb.update_time AS updateTime " +
                        "FROM finance_bill fb JOIN customer c ON c.id = fb.customer_id LEFT JOIN bed b ON b.id = c.bed_id " +
                        "WHERE fb.is_deleted = 0 ");
        if (StringUtils.hasText(customerName)) {
            sql.append(" AND c.customer_name LIKE ? ");
            args.add("%" + customerName.trim() + "%");
        }
        if (StringUtils.hasText(status)) {
            sql.append(" AND fb.status = ? ");
            args.add(status.trim());
        }
        if (StringUtils.hasText(billType)) {
            sql.append(" AND fb.bill_type = ? ");
            args.add(billType.trim());
        }
        sql.append(" ORDER BY fb.id DESC");
        List<Map<String, Object>> list = RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
        for (Map<String, Object> bill : list) {
            Integer billId = ((Number) bill.get("id")).intValue();
            bill.put("payments", payments(billId));
        }
        return list;
    }

    public List<Map<String, Object>> payments(Integer billId) {
        return RowUtil.normalize(jdbc.queryForList(
                "SELECT id, bill_id AS billId, amount, pay_method AS payMethod, pay_time AS payTime, operator_name AS operatorName, remark " +
                        "FROM finance_payment WHERE bill_id = ? ORDER BY id DESC", billId));
    }

    public List<Map<String, Object>> customers() {
        return RowUtil.normalize(jdbc.queryForList(
                "SELECT c.id, c.customer_name AS customerName, c.room_no AS roomNo, b.bed_no AS bedNo " +
                        "FROM customer c LEFT JOIN bed b ON b.id = c.bed_id WHERE c.is_deleted = 0 ORDER BY c.id"));
    }

    public Map<String, Object> summary() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("totalBills", jdbc.queryForObject("SELECT COUNT(*) FROM finance_bill WHERE is_deleted = 0", Integer.class));
        result.put("unpaidCount", jdbc.queryForObject("SELECT COUNT(*) FROM finance_bill WHERE is_deleted = 0 AND status IN ('未支付','部分支付')", Integer.class));
        result.put("receivable", jdbc.queryForObject("SELECT COALESCE(SUM(amount - paid_amount), 0) FROM finance_bill WHERE is_deleted = 0 AND status IN ('未支付','部分支付')", BigDecimal.class));
        result.put("paidThisMonth", jdbc.queryForObject("SELECT COALESCE(SUM(amount), 0) FROM finance_payment WHERE DATE_FORMAT(pay_time, '%Y-%m') = DATE_FORMAT(CURDATE(), '%Y-%m')", BigDecimal.class));
        result.put("refundPending", jdbc.queryForObject("SELECT COUNT(*) FROM finance_refund WHERE status = '待审批'", Integer.class));
        result.put("refundApproved", jdbc.queryForObject("SELECT COALESCE(SUM(amount), 0) FROM finance_refund WHERE status = '已通过'", BigDecimal.class));
        result.put("byType", RowUtil.normalize(jdbc.queryForList(
                "SELECT bill_type AS billType, COUNT(*) AS billCount, COALESCE(SUM(amount),0) AS amount, COALESCE(SUM(paid_amount),0) AS paidAmount, " +
                        "COALESCE(SUM(CASE WHEN status IN ('未支付','部分支付') THEN amount - paid_amount ELSE 0 END),0) AS receivable " +
                        "FROM finance_bill WHERE is_deleted = 0 GROUP BY bill_type ORDER BY bill_type")));
        return result;
    }

    public Map<String, Object> createBill(Integer userId, Map<String, Object> body) {
        Integer customerId = toInt(body.get("customerId"));
        if (customerId == null) {
            throw new BusinessException(400, "请选择客户");
        }
        Integer customerCount = jdbc.queryForObject("SELECT COUNT(*) FROM customer WHERE id = ? AND is_deleted = 0", Integer.class, customerId);
        if (customerCount == null || customerCount == 0) {
            throw new BusinessException(404, "客户不存在或已删除");
        }
        String billType = text(body.get("billType"));
        if (!List.of("床位费", "护理费", "餐费", "护理续费", "押金", "其他").contains(billType)) {
            throw new BusinessException(400, "请选择正确的费用类型");
        }
        BigDecimal amount = parseAmount(body.get("amount"), "账单金额");
        if (amount.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException(400, "账单金额不能为负数");
        }
        jdbc.update("INSERT INTO finance_bill(customer_id, bill_type, amount, paid_amount, status, period, due_date, remark, create_time) VALUES(?,?,?,0,'未支付',?,?,?,NOW())",
                customerId, billType, amount, text(body.get("period")), parseDate(body.get("dueDate")), text(body.get("remark")));
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        return findBill(id);
    }

    @Transactional
    public Map<String, Object> batchGenerate(Map<String, Object> body) {
        String billType = text(body.get("billType"));
        if (!List.of("床位费", "护理费", "餐费", "押金", "其他").contains(billType)) {
            throw new BusinessException(400, "请选择正确的费用类型");
        }
        BigDecimal amount = parseAmount(body.get("amount"), "账单金额");
        String period = text(body.get("period"));
        if (!StringUtils.hasText(period)) {
            LocalDate now = LocalDate.now();
            period = now.getYear() + "-" + String.format("%02d", now.getMonthValue());
        }
        LocalDate dueDate = parseDate(body.get("dueDate"));
        List<Integer> customerIds = jdbc.queryForList("SELECT id FROM customer WHERE is_deleted = 0 ORDER BY id", Integer.class);
        int generated = 0, skipped = 0;
        for (Integer cid : customerIds) {
            Integer exists = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM finance_bill WHERE customer_id = ? AND bill_type = ? AND period = ? AND is_deleted = 0",
                    Integer.class, cid, billType, period);
            if (exists != null && exists > 0) {
                skipped++;
                continue;
            }
            jdbc.update("INSERT INTO finance_bill(customer_id, bill_type, amount, paid_amount, status, period, due_date, remark, create_time) VALUES(?,?,?,0,'未支付',?,?,?,NOW())",
                    cid, billType, amount, period, dueDate, "批量生成：" + billType + " " + period);
            generated++;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("generated", generated);
        result.put("skipped", skipped);
        result.put("period", period);
        return result;
    }

    public Map<String, Object> cancelBill(Integer id) {
        Map<String, Object> bill = findBill(id);
        if (!"未支付".equals(String.valueOf(bill.get("status"))) || RowUtil.decimal(bill.get("paidAmount")).compareTo(BigDecimal.ZERO) > 0) {
            throw new BusinessException(400, "只有未支付的账单可以取消");
        }
        jdbc.update("UPDATE finance_bill SET status = '已取消', update_time = NOW() WHERE id = ?", id);
        return findBill(id);
    }

    @Transactional
    public Map<String, Object> payBill(Integer billId, Map<String, Object> body) {
        Map<String, Object> bill = findBill(billId);
        String status = String.valueOf(bill.get("status"));
        if (List.of("已支付", "已取消", "已退款").contains(status)) {
            throw new BusinessException(400, "该账单当前状态不可收款");
        }
        BigDecimal amount = parseAmount(body.get("amount"), "收款金额");
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(400, "收款金额必须大于0");
        }
        BigDecimal total = RowUtil.decimal(bill.get("amount"));
        BigDecimal paid = RowUtil.decimal(bill.get("paidAmount"));
        BigDecimal remaining = total.subtract(paid);
        if (amount.compareTo(remaining) > 0) {
            throw new BusinessException(400, "收款金额不能超过未收金额 ¥" + remaining);
        }
        UserContext.LoginUser user = UserContext.require();
        String method = StringUtils.hasText(text(body.get("payMethod"))) ? text(body.get("payMethod")) : "现金";
        jdbc.update("INSERT INTO finance_payment(bill_id, amount, pay_method, operator_id, operator_name, remark) VALUES(?,?,?,?,?,?)",
                billId, amount, method, user.getId(), user.getNickname(), text(body.get("remark")));
        BigDecimal newPaid = paid.add(amount);
        String newStatus = newPaid.compareTo(total) >= 0 ? "已支付" : "部分支付";
        String invoiceNo = text(body.get("invoiceNo"));
        if (!StringUtils.hasText(invoiceNo) && "已支付".equals(newStatus)) {
            invoiceNo = "FP" + LocalDate.now().toString().replace("-", "") + String.format("%04d", billId);
        }
        if (StringUtils.hasText(invoiceNo)) {
            jdbc.update("UPDATE finance_bill SET paid_amount = ?, status = ?, invoice_no = ?, update_time = NOW() WHERE id = ?", newPaid, newStatus, invoiceNo, billId);
        } else {
            jdbc.update("UPDATE finance_bill SET paid_amount = ?, status = ?, update_time = NOW() WHERE id = ?", newPaid, newStatus, billId);
        }
        return findBill(billId);
    }

    public Map<String, Object> requestRefund(Integer userId, Integer billId, Map<String, Object> body) {
        Map<String, Object> bill = findBill(billId);
        BigDecimal paid = RowUtil.decimal(bill.get("paidAmount"));
        BigDecimal used = jdbc.queryForObject(
                "SELECT COALESCE(SUM(amount), 0) FROM finance_refund WHERE bill_id = ? AND status IN ('待审批','已通过')",
                BigDecimal.class, billId);
        BigDecimal available = paid.subtract(used == null ? BigDecimal.ZERO : used);
        BigDecimal amount = parseAmount(body.get("amount"), "退款金额");
        if (amount.compareTo(BigDecimal.ZERO) <= 0 || amount.compareTo(available) > 0) {
            throw new BusinessException(400, "退款金额必须大于0且不能超过可退金额 ¥" + available.max(BigDecimal.ZERO));
        }
        String reason = text(body.get("reason"));
        if (!StringUtils.hasText(reason)) {
            throw new BusinessException(400, "请填写退款原因");
        }
        jdbc.update("INSERT INTO finance_refund(bill_id, customer_id, amount, reason, status, apply_by) VALUES(?,?,?,?, '待审批', ?)",
                billId, bill.get("customerId"), amount, reason, userId);
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        return refunds(null).stream().filter(r -> Integer.valueOf(id).equals(r.get("id"))).findFirst().orElse(null);
    }

    public List<Map<String, Object>> refunds(String status) {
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

    private Map<String, Object> findBill(Integer id) {
        List<Map<String, Object>> list = bills(null, null, null).stream().filter(b -> Integer.valueOf(id).equals(b.get("id"))).toList();
        if (list.isEmpty()) {
            throw new BusinessException(404, "账单不存在");
        }
        return list.get(0);
    }

    private BigDecimal parseAmount(Object value, String label) {
        if (value == null || String.valueOf(value).trim().isBlank()) {
            throw new BusinessException(400, label + "不能为空");
        }
        try {
            return new BigDecimal(String.valueOf(value).trim()).setScale(2, java.math.RoundingMode.HALF_UP);
        } catch (NumberFormatException e) {
            throw new BusinessException(400, label + "格式不正确");
        }
    }

    private LocalDate parseDate(Object value) {
        if (value == null || String.valueOf(value).trim().isBlank()) return null;
        try {
            return LocalDate.parse(String.valueOf(value).trim().substring(0, 10));
        } catch (Exception e) {
            throw new BusinessException(400, "日期格式不正确");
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
}
