package com.neusoft.elderlycare.service;

import com.neusoft.elderlycare.common.BusinessException;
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
 * 出账引擎：按入住周期生成月度账单（床位费/护理费/保留床位费）与末期结算账单，幂等可重跑。
 */
@Service
public class BillingService {

    private final JdbcTemplate jdbc;
    private final LedgerService ledger;

    public BillingService(JdbcTemplate jdbc, LedgerService ledger) {
        this.jdbc = jdbc;
        this.ledger = ledger;
    }

    private static String marks(int n) {
        return String.join(",", java.util.Collections.nCopies(n, "?"));
    }

    @Transactional
    public Map<String, Object> runMonthly(String period, String operatorName) {
        YearMonth ym;
        try {
            ym = StringUtils.hasText(period) ? YearMonth.parse(period.trim(), DateTimeFormatter.ofPattern("yyyy-MM")) : YearMonth.now();
        } catch (Exception e) {
            throw new BusinessException(400, "账期格式应为 yyyy-MM");
        }
        String p = ym.format(DateTimeFormatter.ofPattern("yyyy-MM"));
        LocalDate start = ym.atDay(1);
        LocalDate end = ym.atEndOfMonth();
        String sqlRun = "INSERT INTO billing_run(period, status, generated_count, skipped_count, total_amount, started_at, operator_name) VALUES(?, 'RUNNING', 0, 0, 0, NOW(), ?)";
        jdbc.update(sqlRun, p, operatorName);
        Long runId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        int generated = 0, skipped = 0;
        BigDecimal total = BigDecimal.ZERO;
        List<Map<String, Object>> stays = jdbc.queryForList(
                "SELECT * FROM v_active_stay WHERE actual_checkin_date IS NOT NULL AND actual_checkin_date <= ? ORDER BY stay_id", end);
        for (Map<String, Object> stay : stays) {
            Long stayId = ((Number) stay.get("stay_id")).longValue();
            String key = stayId + ":AUTO_MONTHLY:" + p;
            if (ledger.count("SELECT COUNT(*) FROM finance_bill WHERE billing_key = ?", key) > 0) {
                skipped++;
                continue;
            }
            LocalDate checkin = dateVal(stay.get("actual_checkin_date"));
            LocalDate from = checkin.isAfter(start) ? checkin : start;
            LocalDate to = end.isAfter(LocalDate.now()) ? LocalDate.now() : end;
            if (to.isBefore(from)) {
                skipped++;
                continue;
            }
            List<Map<String, Object>> items = buildPeriodItems(stay, from, to, start, end, p);
            if (items.isEmpty()) {
                skipped++;
                continue;
            }
            BigDecimal amount = items.stream().map(i -> (BigDecimal) i.get("amount")).reduce(BigDecimal.ZERO, BigDecimal::add);
            LocalDate due = end.isBefore(LocalDate.now()) ? end.plusDays(7) : LocalDate.now().plusDays(7);
            createBill(((Number) stay.get("customer_id")).intValue(), stayId, "月度账单", "AUTO_MONTHLY", p, from, to, due,
                    key, "系统自动出账 " + p, items);
            generated++;
            total = total.add(amount);
        }
        jdbc.update("UPDATE billing_run SET status = 'COMPLETED', generated_count = ?, skipped_count = ?, total_amount = ?, finished_at = NOW() WHERE id = ?",
                generated, skipped, total, runId);
        return jdbc.queryForMap("SELECT * FROM billing_run WHERE id = ?", runId);
    }

    private List<Map<String, Object>> buildPeriodItems(Map<String, Object> stay, LocalDate from, LocalDate to,
                                                      LocalDate periodStart, LocalDate periodEnd, String period) {
        List<Map<String, Object>> items = new ArrayList<>();
        long days = java.time.temporal.ChronoUnit.DAYS.between(from, to) + 1;
        int daysInMonth = periodEnd.getDayOfMonth();
        boolean fullMonth = !from.isAfter(periodStart) && !to.isBefore(periodEnd);
        Long stayId = ((Number) stay.get("stay_id")).longValue();
        if (stay.get("current_bed_id") != null) {
            List<String> roomTypes = jdbc.queryForList(
                    "SELECT r.room_type FROM bed b JOIN room r ON r.room_no = b.room_no WHERE b.id = ?", String.class,
                    ((Number) stay.get("current_bed_id")).intValue());
            if (!roomTypes.isEmpty()) {
                String roomType = roomTypes.get(0);
                List<Map<String, Object>> rules = jdbc.queryForList(
                        "SELECT * FROM price_rule WHERE room_type = ? AND status = '启用' ORDER BY effective_date DESC, id DESC LIMIT 1", roomType);
                if (!rules.isEmpty()) {
                    BigDecimal daily = LedgerService.nz(decimal(rules.get(0).get("daily_rate")));
                    BigDecimal monthly = LedgerService.nz(decimal(rules.get(0).get("monthly_rate")));
                    BigDecimal rent;
                    if (fullMonth && monthly.compareTo(BigDecimal.ZERO) > 0) rent = monthly;
                    else rent = daily.multiply(BigDecimal.valueOf(days)).setScale(2, RoundingMode.HALF_UP);
                    if (rent.compareTo(BigDecimal.ZERO) > 0) {
                        BigDecimal qty = fullMonth && monthly.compareTo(BigDecimal.ZERO) > 0 ? BigDecimal.ONE : BigDecimal.valueOf(days);
                        BigDecimal unit = fullMonth && monthly.compareTo(BigDecimal.ZERO) > 0 ? monthly : daily;
                        items.add(item("床位费", "床位费：" + roomType + "（" + period + "，" + days + "天）", qty, unit, rent));
                    }
                }
            }
        }
        if (stay.get("level_id") != null) {
            List<Map<String, Object>> levels = jdbc.queryForList("SELECT level_name, monthly_fee FROM nurselevel WHERE id = ?",
                    ((Number) stay.get("level_id")).intValue());
            if (!levels.isEmpty() && decimal(levels.get(0).get("monthly_fee")).compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal fee = LedgerService.nz(decimal(levels.get(0).get("monthly_fee")));
                BigDecimal amount = fullMonth ? fee : fee.multiply(BigDecimal.valueOf(days)).divide(BigDecimal.valueOf(daysInMonth), 2, RoundingMode.HALF_UP);
                if (amount.compareTo(BigDecimal.ZERO) > 0) {
                    String name = String.valueOf(levels.get(0).get("level_name"));
                    items.add(item("护理费", "护理费：" + name + "（" + period + "，" + (fullMonth ? "整月" : days + "天") + "）",
                            fullMonth ? BigDecimal.ONE : BigDecimal.valueOf(days), fullMonth ? fee : fee.divide(BigDecimal.valueOf(daysInMonth), 2, RoundingMode.HALF_UP), amount));
                }
            }
        }
        List<Map<String, Object>> holds = jdbc.queryForList(
                "SELECT fee, hold_type FROM bed_hold WHERE stay_id = ? AND status = '生效中' AND start_date BETWEEN ? AND ?", stayId, periodStart, periodEnd);
        for (Map<String, Object> h : holds) {
            BigDecimal fee = LedgerService.nz(decimal(h.get("fee")));
            if (fee.compareTo(BigDecimal.ZERO) > 0) {
                items.add(item("保留床位费", String.valueOf(h.get("hold_type")) + "（" + periodEnd + "）", BigDecimal.ONE, fee, fee));
            }
        }
        return items;
    }

    private Map<String, Object> item(String feeType, String desc, BigDecimal qty, BigDecimal unitPrice, BigDecimal amount) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("feeType", feeType);
        m.put("description", desc);
        m.put("quantity", qty);
        m.put("unitPrice", unitPrice);
        m.put("amount", amount);
        return m;
    }

    public Long createBill(Integer customerId, Long stayId, String billType, String source, String period,
                           LocalDate periodStart, LocalDate periodEnd, LocalDate dueDate, String billingKey,
                           String remark, List<Map<String, Object>> items) {
        BigDecimal amount = items.stream().map(i -> (BigDecimal) i.get("amount")).reduce(BigDecimal.ZERO, BigDecimal::add);
        String cols = "customer_id, bill_type, amount, paid_amount, status, period, due_date, remark, is_deleted, create_time, "
                + "stay_id, source, period_start, period_end, billing_key, version";
        String sql = "INSERT INTO finance_bill(" + cols + ") VALUES(?,?,?,0,'未支付',?,?,?,0,NOW(),?,?,?,?,?,0)";
        jdbc.update(sql, customerId, billType, amount, period, dueDate, remark, stayId, source, periodStart, periodEnd, billingKey);
        Long billId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        for (Map<String, Object> it : items) {
            jdbc.update("INSERT INTO finance_bill_item(bill_id, fee_type, description, quantity, unit_price, amount) VALUES(?,?,?,?,?,?)",
                    billId, it.get("feeType"), it.get("description"), it.get("quantity"), it.get("unitPrice"), it.get("amount"));
        }
        return billId;
    }

    /** 出账批次列表 */
    public List<Map<String, Object>> runs() {
        return jdbc.queryForList("SELECT * FROM billing_run ORDER BY id DESC LIMIT 20");
    }

    public List<Map<String, Object>> billItems(Integer billId) {
        return jdbc.queryForList("SELECT * FROM finance_bill_item WHERE bill_id = ? ORDER BY id", billId);
    }

    private BigDecimal decimal(Object v) {
        if (v == null) return BigDecimal.ZERO;
        return new BigDecimal(String.valueOf(v));
    }

    private LocalDate dateVal(Object v) {
        if (v == null) return null;
        if (v instanceof java.sql.Date d) return d.toLocalDate();
        if (v instanceof LocalDate d) return d;
        return LocalDate.parse(String.valueOf(v).substring(0, 10));
    }

    /** 退住末期结算账单：按实际在住天数折算当月床位费/护理费；当月已出过整月账单则不重复出账 */
    @Transactional
    public Long createFinalBill(Long stayId, LocalDate checkoutDate) {
        List<Map<String, Object>> exist = jdbc.queryForList("SELECT id FROM finance_bill WHERE billing_key = ?", "FINAL:" + stayId);
        if (!exist.isEmpty()) return ((Number) exist.get(0).get("id")).longValue();
        List<Map<String, Object>> stays = jdbc.queryForList("SELECT * FROM v_active_stay WHERE stay_id = ?", stayId);
        if (stays.isEmpty()) return null;
        Map<String, Object> stay = stays.get(0);
        YearMonth ym = YearMonth.from(checkoutDate);
        String period = ym.format(DateTimeFormatter.ofPattern("yyyy-MM"));
        if (ledger.count("SELECT COUNT(*) FROM finance_bill WHERE stay_id = ? AND source = 'AUTO_MONTHLY' AND period = ?", stayId, period) > 0) {
            return null;
        }
        LocalDate checkin = dateVal(stay.get("actual_checkin_date"));
        LocalDate monthStart = ym.atDay(1);
        LocalDate from = checkin != null && checkin.isAfter(monthStart) ? checkin : monthStart;
        if (checkoutDate.isBefore(from)) return null;
        List<Map<String, Object>> items = buildPeriodItems(stay, from, checkoutDate, monthStart, ym.atEndOfMonth(), period);
        if (items.isEmpty()) return null;
        return createBill(((Number) stay.get("customer_id")).intValue(), stayId, "末期结算", "FINAL_SETTLEMENT",
                "FINAL-" + checkoutDate, from, checkoutDate, LocalDate.now(), "FINAL:" + stayId, "退住末期结算账单", items);
    }
}
