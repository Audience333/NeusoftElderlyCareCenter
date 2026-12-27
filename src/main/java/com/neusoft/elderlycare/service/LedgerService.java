package com.neusoft.elderlycare.service;

import com.neusoft.elderlycare.common.BusinessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 资金流水账本：账单收款、退款、作废、押金收退与抵扣的唯一写入口。
 *  - 账单已收 = 该账单 BILL_PAYMENT + ADJUST 流水之和；退款（BILL_REFUND）不回冲应收、不重新产生欠费。
 *  - 押金余额 = DEPOSIT_IN + DEPOSIT_DEDUCT(负数) + DEPOSIT_REFUND(负数)。
 *  - 流水只插入不修改，作废通过插入反向 ADJUST 实现。
 */
@Service
public class LedgerService {

    private static final AtomicLong SEQ = new AtomicLong(System.currentTimeMillis() % 100000);
    private final JdbcTemplate jdbc;

    public LedgerService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public static BigDecimal nz(BigDecimal v) {
        return (v == null ? BigDecimal.ZERO : v).setScale(2, RoundingMode.HALF_UP);
    }

    public int count(String sql, Object... args) {
        Integer v = jdbc.queryForObject(sql, Integer.class, args);
        return v == null ? 0 : v;
    }

    public BigDecimal depositBalance(Long stayId) {
        BigDecimal v = jdbc.queryForObject(
                "SELECT COALESCE(SUM(amount), 0) FROM finance_transaction WHERE stay_id = ? AND txn_type IN ('DEPOSIT_IN','DEPOSIT_DEDUCT','DEPOSIT_REFUND')",
                BigDecimal.class, stayId);
        return nz(v);
    }

    public BigDecimal unpaidTotal(Long stayId) {
        BigDecimal v = jdbc.queryForObject(
                "SELECT COALESCE(SUM(GREATEST(amount - paid_amount, 0)), 0) FROM finance_bill WHERE stay_id = ? AND is_deleted = 0 AND status IN ('未支付','部分支付')",
                BigDecimal.class, stayId);
        return nz(v);
    }

    public BigDecimal paidOnBill(long billId) {
        BigDecimal v = jdbc.queryForObject(
                "SELECT COALESCE(SUM(CASE WHEN txn_type IN ('BILL_PAYMENT','ADJUST') THEN amount ELSE 0 END), 0) FROM finance_transaction WHERE bill_id = ?",
                BigDecimal.class, billId);
        return nz(v);
    }

    public BigDecimal refundedOnBill(long billId) {
        BigDecimal v = jdbc.queryForObject(
                "SELECT COALESCE(SUM(-amount), 0) FROM finance_transaction WHERE bill_id = ? AND txn_type = 'BILL_REFUND'",
                BigDecimal.class, billId);
        return nz(v);
    }

    private static String marks(int n) {
        return String.join(",", java.util.Collections.nCopies(n, "?"));
    }

    public Map<String, Object> record(String txnType, BigDecimal amount, Integer customerId, Long stayId, Long billId,
                                      String method, String channel, String refNo, String remark, String operatorName,
                                      Integer operatorId, LocalDateTime occurredAt) {
        if (refNo != null) {
            List<Map<String, Object>> exists = jdbc.queryForList("SELECT * FROM finance_transaction WHERE ref_no = ?", refNo);
            if (!exists.isEmpty()) return exists.get(0);
        }
        String txnNo = "TX" + System.currentTimeMillis() + String.format("%04d", SEQ.incrementAndGet() % 10000);
        String sql = "INSERT INTO finance_transaction(txn_no, stay_id, customer_id, bill_id, txn_type, amount, method, "
                + "channel, ref_no, operator_id, operator_name, occurred_at, remark) VALUES(" + marks(13) + ")";
        jdbc.update(sql, txnNo, stayId, customerId, billId, txnType, nz(amount), method == null ? "现金" : method,
                channel == null ? "STAFF" : channel, refNo, operatorId, operatorName,
                occurredAt == null ? LocalDateTime.now() : occurredAt, remark);
        return jdbc.queryForMap("SELECT * FROM finance_transaction WHERE txn_no = ?", txnNo);
    }

    @Transactional
    public Map<String, Object> payBill(Integer billId, BigDecimal amount, String method, String channel, String refNo,
                                       String operatorName, Integer operatorId, String remark) {
        if (refNo != null) {
            List<Map<String, Object>> exists = jdbc.queryForList("SELECT * FROM finance_transaction WHERE ref_no = ?", refNo);
            if (!exists.isEmpty()) return recomputeBill(billId);
        }
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM finance_bill WHERE id = ? AND is_deleted = 0 FOR UPDATE", billId);
        if (rows.isEmpty()) throw new BusinessException(404, "账单不存在");
        Map<String, Object> bill = rows.get(0);
        String status = String.valueOf(bill.get("status"));
        if (List.of("已取消").contains(status)) throw new BusinessException(400, "该账单已取消，不可收款");
        BigDecimal amt = nz(amount);
        if (amt.compareTo(BigDecimal.ZERO) <= 0) throw new BusinessException(400, "收款金额必须大于0");
        BigDecimal total = nz(new BigDecimal(String.valueOf(bill.get("amount"))));
        BigDecimal remaining = total.subtract(paidOnBill(billId));
        if (amt.compareTo(remaining) > 0) throw new BusinessException(400, "收款金额不能超过未收金额 ¥" + remaining);
        record("BILL_PAYMENT", amt, intVal(bill.get("customer_id")), longVal(bill.get("stay_id")), billId.longValue(),
                method, channel, refNo, remark, operatorName, operatorId, LocalDateTime.now());
        return recomputeBill(billId);
    }

    public Map<String, Object> recomputeBill(Integer billId) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM finance_bill WHERE id = ?", billId);
        if (rows.isEmpty()) throw new BusinessException(404, "账单不存在");
        Map<String, Object> bill = rows.get(0);
        BigDecimal total = nz(new BigDecimal(String.valueOf(bill.get("amount"))));
        BigDecimal paid = paidOnBill(billId);
        String status = String.valueOf(bill.get("status"));
        if (!"已取消".equals(status)) {
            status = paid.compareTo(BigDecimal.ZERO) <= 0 ? "未支付" : (paid.compareTo(total) >= 0 ? "已支付" : "部分支付");
        }
        String invoiceNo = bill.get("invoice_no") == null ? null : String.valueOf(bill.get("invoice_no"));
        if (invoiceNo == null && "已支付".equals(status)) {
            invoiceNo = "FP" + java.time.LocalDate.now().toString().replace("-", "") + String.format("%04d", billId);
        }
        jdbc.update("UPDATE finance_bill SET paid_amount = ?, status = ?, invoice_no = ?, update_time = NOW(), version = version + 1 WHERE id = ?",
                paid, status, invoiceNo, billId);
        return jdbc.queryForMap("SELECT * FROM finance_bill WHERE id = ?", billId);
    }

    private Integer intVal(Object v) {
        return v == null ? null : ((Number) v).intValue();
    }

    private Long longVal(Object v) {
        return v == null ? null : ((Number) v).longValue();
    }

    @Transactional
    public Map<String, Object> voidPayment(Long txnId, String reason, String operatorName, Integer operatorId) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM finance_transaction WHERE id = ? FOR UPDATE", txnId);
        if (rows.isEmpty()) throw new BusinessException(404, "流水不存在");
        Map<String, Object> txn = rows.get(0);
        if (!"BILL_PAYMENT".equals(String.valueOf(txn.get("txn_type"))) || txn.get("bill_id") == null) {
            throw new BusinessException(400, "只有账单收款流水可以作废");
        }
        if (txn.get("reversed") != null && ((Number) txn.get("reversed")).intValue() == 1) {
            throw new BusinessException(400, "该笔收款已作废");
        }
        BigDecimal amount = nz(new BigDecimal(String.valueOf(txn.get("amount"))));
        Long billId = ((Number) txn.get("bill_id")).longValue();
        record("ADJUST", amount.negate(), intVal(txn.get("customer_id")), longVal(txn.get("stay_id")), billId,
                "收款作废", "STAFF", "VOID-" + txnId, reason == null ? "收款作废" : reason, operatorName, operatorId, LocalDateTime.now());
        jdbc.update("UPDATE finance_transaction SET reversed = 1 WHERE id = ?", txnId);
        return recomputeBill(billId.intValue());
    }

    @Transactional
    public Map<String, Object> executeRefund(Integer refundId, String operatorName, Integer operatorId) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM finance_refund WHERE id = ? FOR UPDATE", refundId);
        if (rows.isEmpty()) throw new BusinessException(404, "退款申请不存在");
        Map<String, Object> refund = rows.get(0);
        if (!"已批准".equals(String.valueOf(refund.get("status")))) {
            throw new BusinessException(400, "只有院长已批准的退款申请可以执行退款");
        }
        Long billId = ((Number) refund.get("bill_id")).longValue();
        BigDecimal amount = nz(new BigDecimal(String.valueOf(refund.get("amount"))));
        BigDecimal refundable = paidOnBill(billId.intValue()).subtract(refundedOnBill(billId.intValue()));
        if (amount.compareTo(refundable) > 0) throw new BusinessException(400, "退款金额超过该账单可退金额 ¥" + refundable);
        Map<String, Object> txn = record("BILL_REFUND", amount.negate(), intVal(refund.get("customer_id")), null, billId,
                "退款", "STAFF", "RF-" + refundId, String.valueOf(refund.get("reason")), operatorName, operatorId, LocalDateTime.now());
        jdbc.update("UPDATE finance_refund SET status = '已退款', txn_id = ?, executed_by = ?, executed_at = NOW() WHERE id = ?",
                ((Number) txn.get("id")).longValue(), operatorName, refundId);
        return jdbc.queryForMap("SELECT * FROM finance_refund WHERE id = ?", refundId);
    }

    @Transactional
    public Map<String, Object> collectDeposit(Long stayId, BigDecimal amount, String method, String remark, String operatorName, Integer operatorId) {
        Map<String, Object> stay = requireStay(stayId);
        BigDecimal amt = nz(amount);
        if (amt.compareTo(BigDecimal.ZERO) <= 0) throw new BusinessException(400, "押金金额必须大于0");
        return record("DEPOSIT_IN", amt, intVal(stay.get("customer_id")), stayId, null, method, "STAFF",
                "DEP-IN-" + stayId + "-" + System.nanoTime(), remark, operatorName, operatorId, LocalDateTime.now());
    }

    @Transactional
    public Map<String, Object> refundDeposit(Long stayId, BigDecimal amount, String remark, String operatorName, Integer operatorId) {
        Map<String, Object> stay = requireStay(stayId);
        BigDecimal amt = nz(amount);
        if (amt.compareTo(BigDecimal.ZERO) <= 0) throw new BusinessException(400, "退还押金金额必须大于0");
        if (amt.compareTo(depositBalance(stayId)) > 0) throw new BusinessException(400, "退还金额超过押金余额 ¥" + depositBalance(stayId));
        return record("DEPOSIT_REFUND", amt.negate(), intVal(stay.get("customer_id")), stayId, null, "押金退还", "STAFF",
                "DEP-OUT-" + stayId + "-" + System.nanoTime(), remark, operatorName, operatorId, LocalDateTime.now());
    }

    /** 用押金抵扣账单：同时写一笔押金扣减（负数）和一笔账单收款，押金余额与账单已收同步变化 */
    @Transactional
    public Map<String, Object> applyDepositToBill(Long stayId, Integer billId, BigDecimal amount, String operatorName, Integer operatorId) {
        Map<String, Object> stay = requireStay(stayId);
        Map<String, Object> bill = jdbc.queryForMap("SELECT * FROM finance_bill WHERE id = ? AND is_deleted = 0 FOR UPDATE", billId);
        if (!stayId.equals(longVal(bill.get("stay_id")))) throw new BusinessException(400, "账单不属于该入住周期，不能用该周期押金抵扣");
        BigDecimal remaining = nz(new BigDecimal(String.valueOf(bill.get("amount")))).subtract(paidOnBill(billId));
        BigDecimal balance = depositBalance(stayId);
        BigDecimal amt = nz(amount).min(remaining).min(balance);
        if (amt.compareTo(BigDecimal.ZERO) <= 0) return recomputeBill(billId);
        String group = "DEP-USE-" + stayId + "-" + billId + "-" + System.nanoTime();
        record("DEPOSIT_DEDUCT", amt.negate(), intVal(stay.get("customer_id")), stayId, billId.longValue(), "押金抵扣", "DEPOSIT",
                group, "押金抵扣账单#" + billId, operatorName, operatorId, LocalDateTime.now());
        jdbc.update("INSERT INTO finance_transaction(txn_no, stay_id, customer_id, bill_id, txn_type, amount, method, channel, ref_no, operator_id, operator_name, occurred_at, remark) VALUES(?,?,?,?, 'BILL_PAYMENT', ?, '押金抵扣', 'DEPOSIT', ?, ?, ?, NOW(), ?)",
                "TX" + System.nanoTime(), stayId, intVal(stay.get("customer_id")), billId, amt, group + "-P", operatorId, operatorName, "押金抵扣账单#" + billId);
        return recomputeBill(billId);
    }

    public List<Map<String, Object>> transactions(Long stayId, Long billId) {
        if (stayId != null) {
            return jdbc.queryForList("SELECT * FROM finance_transaction WHERE stay_id = ? ORDER BY id DESC", stayId);
        }
        if (billId != null) {
            return jdbc.queryForList("SELECT * FROM finance_transaction WHERE bill_id = ? ORDER BY id DESC", billId);
        }
        return jdbc.queryForList("SELECT * FROM finance_transaction ORDER BY id DESC LIMIT 300");
    }

    private Map<String, Object> requireStay(Long stayId) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM stay WHERE id = ?", stayId);
        if (rows.isEmpty()) throw new BusinessException(404, "入住周期不存在");
        return rows.get(0);
    }
}
