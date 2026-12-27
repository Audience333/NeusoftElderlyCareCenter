package com.neusoft.elderlycare.service;

import com.neusoft.elderlycare.common.BusinessException;
import com.neusoft.elderlycare.util.UserContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 退住结算：生成末期账单 → 押金抵扣欠费 → 退还押金余额 → 记录欠费 → 关闭入住周期并释放床位。
 * 所有动作幂等；退住不再依赖“账单必须付清”才放人，未结清部分作为应收继续留在财务。
 */
@Service
public class CheckoutService {

    private final JdbcTemplate jdbc;
    private final LedgerService ledger;
    private final BillingService billingService;
    private final StayService stayService;

    public CheckoutService(JdbcTemplate jdbc, LedgerService ledger, BillingService billingService, StayService stayService) {
        this.jdbc = jdbc;
        this.ledger = ledger;
        this.billingService = billingService;
        this.stayService = stayService;
    }

    public static String operatorName() {
        UserContext.LoginUser u = UserContext.get();
        return u == null || !StringUtils.hasText(u.getNickname()) ? "系统" : u.getNickname();
    }

    public List<Map<String, Object>> listSettlements(String status) {
        StringBuilder sql = new StringBuilder(
                "SELECT cs.*, s.stay_no, s.customer_id, c.customer_name AS customerName, c.room_no AS roomNo, "
                        + "b.bed_no AS bedNo FROM checkout_settlement cs JOIN stay s ON s.id = cs.stay_id "
                        + "JOIN customer c ON c.id = s.customer_id LEFT JOIN bed b ON b.id = s.current_bed_id WHERE 1=1 ");
        java.util.ArrayList<Object> args = new java.util.ArrayList<>();
        if (StringUtils.hasText(status)) {
            sql.append(" AND cs.status = ? ");
            args.add(status.trim());
        }
        sql.append(" ORDER BY cs.id DESC");
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    public Map<String, Object> getSettlement(Long id) {
        return listSettlements(null).stream().filter(s -> ((Number) s.get("id")).longValue() == id).findFirst()
                .orElseThrow(() -> new BusinessException(404, "退住结算单不存在"));
    }

    @Transactional
    public Map<String, Object> startSettlement(Long stayId, Integer backdownId, int checkoutType, LocalDate checkoutDate, String reason) {
        LocalDate date = checkoutDate == null ? LocalDate.now() : checkoutDate;
        List<Map<String, Object>> existing = jdbc.queryForList("SELECT * FROM checkout_settlement WHERE stay_id = ?", stayId);
        Long settlementId;
        if (existing.isEmpty()) {
            Long finalBillId = billingService.createFinalBill(stayId, date);
            jdbc.update("INSERT INTO checkout_settlement(stay_id, backdown_id, status, checkout_date, checkout_type, final_bill_id, remark) VALUES(?,?, 'READY', ?, ?, ?, ?)",
                    stayId, backdownId, date, checkoutType, finalBillId, reason);
            settlementId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        } else {
            settlementId = ((Number) existing.get(0).get("id")).longValue();
            if ("SETTLED".equals(String.valueOf(existing.get(0).get("status")))) return getSettlement(settlementId);
            if (backdownId != null) {
                jdbc.update("UPDATE checkout_settlement SET backdown_id = COALESCE(backdown_id, ?) WHERE id = ?", backdownId, settlementId);
            }
        }
        return settle(settlementId);
    }

    @Transactional
    public Map<String, Object> settle(Long settlementId) {
        Map<String, Object> s = getSettlement(settlementId);
        if ("SETTLED".equals(String.valueOf(s.get("status")))) return s;
        Long stayId = ((Number) s.get("stay_id")).longValue();
        LocalDate checkoutDate = s.get("checkout_date") instanceof java.sql.Date d ? d.toLocalDate() : LocalDate.parse(String.valueOf(s.get("checkout_date")).substring(0, 10));
        int checkoutType = s.get("checkout_type") == null ? 0 : ((Number) s.get("checkout_type")).intValue();
        String operator = operatorName();
        Integer operatorId = UserContext.getUserId();
        if (s.get("final_bill_id") == null && stayService.findStay(stayId) != null) {
            Long finalBillId = billingService.createFinalBill(stayId, checkoutDate);
            if (finalBillId != null) jdbc.update("UPDATE checkout_settlement SET final_bill_id = ? WHERE id = ?", finalBillId, settlementId);
        }
        // 押金依次抵扣该周期未结清账单
        List<Map<String, Object>> unpaidBills = jdbc.queryForList(
                "SELECT id FROM finance_bill WHERE stay_id = ? AND is_deleted = 0 AND status IN ('未支付','部分支付') ORDER BY id", stayId);
        for (Map<String, Object> bill : unpaidBills) {
            if (ledger.depositBalance(stayId).compareTo(BigDecimal.ZERO) <= 0) break;
            ledger.applyDepositToBill(stayId, ((Number) bill.get("id")).intValue(), ledger.depositBalance(stayId), operator, operatorId);
        }
        // 退还押金余额
        BigDecimal balance = ledger.depositBalance(stayId);
        if (balance.compareTo(BigDecimal.ZERO) > 0) {
            ledger.refundDeposit(stayId, balance, "退住结算自动退还押金余额", operator, operatorId);
        }
        BigDecimal depositIn = LedgerService.nz(jdbc.queryForObject(
                "SELECT COALESCE(SUM(amount), 0) FROM finance_transaction WHERE stay_id = ? AND txn_type = 'DEPOSIT_IN'", BigDecimal.class, stayId));
        BigDecimal deducted = LedgerService.nz(jdbc.queryForObject(
                "SELECT COALESCE(SUM(-amount), 0) FROM finance_transaction WHERE stay_id = ? AND txn_type = 'DEPOSIT_DEDUCT'", BigDecimal.class, stayId));
        BigDecimal refunded = LedgerService.nz(jdbc.queryForObject(
                "SELECT COALESCE(SUM(-amount), 0) FROM finance_transaction WHERE stay_id = ? AND txn_type = 'DEPOSIT_REFUND'", BigDecimal.class, stayId));
        BigDecimal arrears = ledger.unpaidTotal(stayId);
        jdbc.update("UPDATE checkout_settlement SET status = 'SETTLED', deposit_in_total = ?, deposit_deduction = ?, deposit_refund = ?, arrears_amount = ?, settled_by = ?, settled_at = NOW() WHERE id = ?",
                depositIn, deducted, refunded, arrears, operator, settlementId);
        String reason = s.get("remark") == null ? "退住" : String.valueOf(s.get("remark"));
        stayService.closeStay(stayId, checkoutType, checkoutDate, reason);
        return getSettlement(settlementId);
    }
}
