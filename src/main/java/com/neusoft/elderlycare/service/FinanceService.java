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
    private final LedgerService ledger;
    private final StayService stayService;
    private final BillingService billingService;
    private final CheckoutService checkoutService;

    public FinanceService(JdbcTemplate jdbc, LedgerService ledger, StayService stayService,
                          BillingService billingService, CheckoutService checkoutService) {
        this.jdbc = jdbc;
        this.ledger = ledger;
        this.stayService = stayService;
        this.billingService = billingService;
        this.checkoutService = checkoutService;
    }

    public List<Map<String, Object>> bills(String customerName, String status, String billType) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT fb.id, fb.customer_id AS customerId, c.customer_name AS customerName, c.room_no AS roomNo, b.bed_no AS bedNo, " +
                        "fb.bill_type AS billType, fb.amount, fb.paid_amount AS paidAmount, fb.status, fb.period, fb.due_date AS dueDate, " +
                        "fb.invoice_no AS invoiceNo, fb.remark, fb.create_time AS createTime, fb.update_time AS updateTime, " +
                        "fb.stay_id AS stayId, fb.source, fb.billing_key AS billingKey " +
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
                "SELECT id, bill_id AS billId, txn_type AS txnType, amount, method AS payMethod, channel, ref_no AS refNo, "
                        + "occurred_at AS payTime, operator_name AS operatorName, reversed, remark "
                        + "FROM finance_transaction WHERE bill_id = ? ORDER BY id DESC", billId));
    }

    public List<Map<String, Object>> customers() {
        return RowUtil.normalize(jdbc.queryForList(
                "SELECT c.id, c.customer_name AS customerName, c.room_no AS roomNo, b.bed_no AS bedNo, s.id AS stayId " +
                        "FROM customer c JOIN stay s ON s.customer_id = c.id AND s.status IN ('IN_RESIDENCE','OUT','HOSPITAL') " +
                        "LEFT JOIN bed b ON b.id = s.current_bed_id WHERE c.is_deleted = 0 ORDER BY c.id"));
    }

    public Map<String, Object> summary() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("totalBills", jdbc.queryForObject("SELECT COUNT(*) FROM finance_bill WHERE is_deleted = 0", Integer.class));
        result.put("unpaidCount", jdbc.queryForObject("SELECT COUNT(*) FROM finance_bill WHERE is_deleted = 0 AND status IN ('未支付','部分支付')", Integer.class));
        result.put("receivable", jdbc.queryForObject("SELECT COALESCE(SUM(amount - paid_amount), 0) FROM finance_bill WHERE is_deleted = 0 AND status IN ('未支付','部分支付')", BigDecimal.class));
        result.put("paidThisMonth", jdbc.queryForObject("SELECT COALESCE(SUM(amount), 0) FROM finance_transaction WHERE txn_type IN ('BILL_PAYMENT','ADJUST') AND DATE_FORMAT(occurred_at, '%Y-%m') = DATE_FORMAT(CURDATE(), '%Y-%m')", BigDecimal.class));
        result.put("refundPending", jdbc.queryForObject("SELECT COUNT(*) FROM finance_refund WHERE status = '待审批'", Integer.class));
        result.put("refundApproved", jdbc.queryForObject("SELECT COALESCE(SUM(-amount), 0) FROM finance_transaction WHERE txn_type = 'BILL_REFUND'", BigDecimal.class));
        result.put("depositBalance", jdbc.queryForObject("SELECT COALESCE(SUM(amount), 0) FROM finance_transaction WHERE txn_type IN ('DEPOSIT_IN','DEPOSIT_DEDUCT','DEPOSIT_REFUND')", BigDecimal.class));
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
        Map<String, Object> stay = stayService.findInHouseStay(customerId);
        if (stay == null) throw new BusinessException(400, "该客户当前不在住，不能新建账单（退住费用请在退住结算中处理）");
        String billType = text(body.get("billType"));
        if (!List.of("床位费", "护理费", "餐费", "护理续费", "押金", "其他", "护理项目购买", "月度账单", "末期结算", "保留床位费").contains(billType)) {
            throw new BusinessException(400, "请选择正确的费用类型");
        }
        BigDecimal amount = parseAmount(body.get("amount"), "账单金额");
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(400, "账单金额必须大于0");
        }
        LocalDate due = parseDate(body.get("dueDate"));
        if (due == null) due = LocalDate.now().plusDays(7);
        jdbc.update("INSERT INTO finance_bill(customer_id, bill_type, amount, paid_amount, status, period, due_date, remark, create_time, stay_id, source) VALUES(?,?,?,0,'未支付',?,?,?,NOW(),?, 'MANUAL')",
                customerId, billType, amount, text(body.get("period")), due, text(body.get("remark")), ((Number) stay.get("id")).longValue());
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        BigDecimal unitPrice = amount;
        jdbc.update("INSERT INTO finance_bill_item(bill_id, fee_type, description, quantity, unit_price, amount) VALUES(?,?,?,1,?,?)",
                id, billType, text(body.get("remark")) == null ? billType : text(body.get("remark")), unitPrice, amount);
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
        if (dueDate == null) dueDate = LocalDate.now().plusDays(7);
        List<Map<String, Object>> stays = jdbc.queryForList(
                "SELECT customer_id, id AS stay_id FROM stay WHERE status IN ('IN_RESIDENCE','OUT','HOSPITAL') ORDER BY id");
        int generated = 0, skipped = 0;
        for (Map<String, Object> st : stays) {
            Integer cid = ((Number) st.get("customer_id")).intValue();
            Long stayId = ((Number) st.get("stay_id")).longValue();
            Integer exists = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM finance_bill WHERE stay_id = ? AND bill_type = ? AND period = ? AND is_deleted = 0",
                    Integer.class, stayId, billType, period);
            if (exists != null && exists > 0) {
                skipped++;
                continue;
            }
            jdbc.update("INSERT INTO finance_bill(customer_id, bill_type, amount, paid_amount, status, period, due_date, remark, create_time, stay_id, source) VALUES(?,?,?,0,'未支付',?,?,?,NOW(),?, 'BATCH')",
                    cid, billType, amount, period, dueDate, "批量生成：" + billType + " " + period, stayId);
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
        UserContext.LoginUser user = UserContext.require();
        BigDecimal amount = parseAmount(body.get("amount"), "收款金额");
        String method = StringUtils.hasText(text(body.get("payMethod"))) ? text(body.get("payMethod")) : "现金";
        String refNo = StringUtils.hasText(text(body.get("refNo"))) ? text(body.get("refNo")) : null;
        ledger.payBill(billId, amount, method, "STAFF", refNo, user.getNickname(), user.getId(), text(body.get("remark")));
        return findBill(billId);
    }

    public Map<String, Object> requestRefund(Integer userId, Integer billId, Map<String, Object> body) {
        Map<String, Object> bill = findBill(billId);
        // 可退金额 = 已收（流水） - 已执行退款（BILL_REFUND 流水） - 在途退款申请（待审批/已批准）
        BigDecimal used = jdbc.queryForObject(
                "SELECT COALESCE(SUM(amount), 0) FROM finance_refund WHERE bill_id = ? AND status IN ('待审批','已批准')",
                BigDecimal.class, billId);
        BigDecimal available = ledger.paidOnBill(billId).subtract(ledger.refundedOnBill(billId))
                .subtract(used == null ? BigDecimal.ZERO : used);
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

    // ===================== 资金流水、押金、出账与退住结算 =====================

    public Map<String, Object> executeRefund(Integer refundId) {
        UserContext.LoginUser user = UserContext.require();
        Map<String, Object> r = ledger.executeRefund(refundId, user.getNickname(), user.getId());
        return RowUtil.normalizeOne(r);
    }

    public Map<String, Object> voidPayment(Long txnId, String reason) {
        UserContext.LoginUser user = UserContext.require();
        Map<String, Object> bill = ledger.voidPayment(txnId, reason, user.getNickname(), user.getId());
        return findBill(((Number) bill.get("id")).intValue());
    }

    public Map<String, Object> collectDeposit(Map<String, Object> body) {
        Long stayId = resolveStayId(body);
        UserContext.LoginUser user = UserContext.require();
        BigDecimal amount = parseAmount(body.get("amount"), "押金金额");
        Map<String, Object> txn = ledger.collectDeposit(stayId, amount, StringUtils.hasText(text(body.get("method"))) ? text(body.get("method")) : "现金",
                text(body.get("remark")), user.getNickname(), user.getId());
        return RowUtil.normalizeOne(txn);
    }

    public Map<String, Object> refundDeposit(Map<String, Object> body) {
        Long stayId = resolveStayId(body);
        UserContext.LoginUser user = UserContext.require();
        BigDecimal amount = parseAmount(body.get("amount"), "退还押金金额");
        return RowUtil.normalizeOne(ledger.refundDeposit(stayId, amount, text(body.get("remark")), user.getNickname(), user.getId()));
    }

    public Map<String, Object> depositSummary(Long stayId) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("stayId", stayId);
        m.put("balance", ledger.depositBalance(stayId));
        m.put("transactions", RowUtil.normalize(ledger.transactions(stayId, null)));
        return m;
    }

    public List<Map<String, Object>> transactions(Long stayId, Long billId) {
        return RowUtil.normalize(ledger.transactions(stayId, billId));
    }

    public Map<String, Object> runBilling(String period) {
        UserContext.LoginUser user = UserContext.require();
        Map<String, Object> run = billingService.runMonthly(period, user.getNickname());
        return RowUtil.normalizeOne(run);
    }

    public List<Map<String, Object>> billingRuns() {
        return RowUtil.normalize(billingService.runs());
    }

    public List<Map<String, Object>> billItems(Integer billId) {
        return RowUtil.normalize(billingService.billItems(billId));
    }

    public List<Map<String, Object>> settlements(String status) {
        return RowUtil.normalize(checkoutService.listSettlements(status));
    }

    private Long resolveStayId(Map<String, Object> body) {
        Object sid = body.get("stayId");
        if (sid != null && StringUtils.hasText(String.valueOf(sid))) return Long.valueOf(String.valueOf(sid));
        Integer customerId = toInt(body.get("customerId"));
        if (customerId == null) throw new BusinessException(400, "请选择客户或入住周期");
        Map<String, Object> stay = stayService.findInHouseStay(customerId);
        if (stay == null) throw new BusinessException(400, "该客户当前不在住，无法办理押金业务");
        return ((Number) stay.get("id")).longValue();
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
