package com.neusoft.elderlycare.service;

import com.neusoft.elderlycare.common.RowUtil;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 运营优化 P3：统一预警中心与运营分析指标（规则预警 + 预防性维护建议）
 */
@Service
public class OpsInsightService {

    private final JdbcTemplate jdbc;

    public OpsInsightService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Map<String, Object>> alerts() {
        List<Map<String, Object>> list = new ArrayList<>();
        int seq = 1;
        // 1 床位故障超时
        for (Map<String, Object> r : RowUtil.normalize(jdbc.queryForList(
                "SELECT f.id, f.bed_id AS bedId, f.room_no AS roomNo, b.bed_no AS bedNo, c.customer_name AS customerName, f.fault_part AS faultPart, f.severity, f.status, " +
                        "TIMESTAMPDIFF(HOUR, f.report_time, NOW()) AS hours, f.report_time AS reportTime FROM bed_fault f JOIN bed b ON b.id = f.bed_id " +
                        "LEFT JOIN customer c ON c.id = f.customer_id WHERE f.is_deleted = 0 AND f.status NOT IN ('已完成','已报废') ORDER BY f.id DESC"))) {
            long hours = ((Number) r.get("hours")).longValue();
            boolean danger = "紧急".equals(r.get("severity")) || "重要".equals(r.get("severity")) || hours >= 24 || "待验收".equals(r.get("status"));
            list.add(alert(seq++, danger ? "danger" : "warning", "床位故障", "床位故障未闭环：" + r.get("roomNo") + " / " + r.get("bedNo"),
                    "故障部位：" + r.get("faultPart") + "，等级：" + r.get("severity") + "，状态：" + r.get("status") + "，已持续 " + hours + " 小时" + (r.get("customerName") == null ? "" : "，住客：" + r.get("customerName")),
                    r.get("reportTime"), r.get("customerName"), r.get("roomNo"), r.get("bedNo")));
        }
        // 2 清洁消毒待办
        for (Map<String, Object> r : RowUtil.normalize(jdbc.queryForList(
                "SELECT cr.id, cr.bed_id AS bedId, b.room_no AS roomNo, b.bed_no AS bedNo, cr.cleaning_type AS cleaningType, cr.status, " +
                        "TIMESTAMPDIFF(HOUR, COALESCE(cr.finish_time, cr.start_time), NOW()) AS hours, cr.start_time AS startTime " +
                        "FROM bed_cleaning_record cr JOIN bed b ON b.id = cr.bed_id WHERE cr.status IN ('待执行','待验收','不合格') ORDER BY cr.id DESC"))) {
            long hours = ((Number) r.get("hours")).longValue();
            boolean danger = hours >= 8 || "不合格".equals(r.get("status"));
            list.add(alert(seq++, danger ? "danger" : "warning", "清洁消毒", "床位待清洁消毒验收：" + r.get("roomNo") + " / " + r.get("bedNo"),
                    ("TERMINAL".equals(r.get("cleaningType")) ? "终末消毒" : "常规清洁") + "，状态：" + r.get("status") + "，已等待 " + hours + " 小时",
                    r.get("startTime"), null, r.get("roomNo"), r.get("bedNo")));
        }
        // 3 重复故障 -> 预防性维护建议
        for (Map<String, Object> r : RowUtil.normalize(jdbc.queryForList(
                "SELECT f.bed_id AS bedId, b.room_no AS roomNo, b.bed_no AS bedNo, COUNT(*) AS faultCount FROM bed_fault f JOIN bed b ON b.id = f.bed_id " +
                        "WHERE f.is_deleted = 0 AND f.report_time >= DATE_SUB(NOW(), INTERVAL 90 DAY) GROUP BY f.bed_id, b.room_no, b.bed_no HAVING COUNT(*) >= 2"))) {
            list.add(alert(seq++, "info", "预防性维护", "床位反复故障，建议预防性维护：" + r.get("roomNo") + " / " + r.get("bedNo"),
                    "近 90 天累计故障 " + r.get("faultCount") + " 次，建议安排全面检修或更换", null, null, r.get("roomNo"), r.get("bedNo")));
        }
        // 4 隔离到期未解除
        for (Map<String, Object> r : RowUtil.normalize(jdbc.queryForList(
                "SELECT i.id, i.customer_id AS customerId, c.customer_name AS customerName, c.room_no AS roomNo, b.bed_no AS bedNo, i.isolation_type AS isolationType, i.end_date AS endDate " +
                        "FROM isolation_assessment i JOIN customer c ON c.id = i.customer_id LEFT JOIN bed b ON b.id = c.bed_id " +
                        "WHERE i.status = '隔离中' AND i.end_date IS NOT NULL AND i.end_date <= DATE_ADD(CURDATE(), INTERVAL 1 DAY) " +
                        "AND EXISTS (SELECT 1 FROM stay s WHERE s.customer_id = c.id AND s.status IN ('IN_RESIDENCE','OUT','HOSPITAL'))"))) {
            list.add(alert(seq++, "warning", "感染控制", "隔离评估即将到期/已到期：" + r.get("customerName"),
                    "隔离类型：" + r.get("isolationType") + "，计划结束日期：" + r.get("endDate") + "，请及时复评是否解除",
                    r.get("endDate"), r.get("customerName"), r.get("roomNo"), r.get("bedNo")));
        }
        // 5 合同到期
        for (Map<String, Object> r : RowUtil.normalize(jdbc.queryForList(
                "SELECT c.id AS customerId, c.customer_name AS customerName, c.room_no AS roomNo, b.bed_no AS bedNo, c.expiration_date AS expirationDate, DATEDIFF(c.expiration_date, CURDATE()) AS daysLeft " +
                        "FROM customer c LEFT JOIN bed b ON b.id = c.bed_id WHERE c.is_deleted = 0 AND c.expiration_date BETWEEN CURDATE() AND DATE_ADD(CURDATE(), INTERVAL 30 DAY) " +
                        "AND EXISTS (SELECT 1 FROM stay s WHERE s.customer_id = c.id AND s.status IN ('IN_RESIDENCE','OUT','HOSPITAL')) ORDER BY c.expiration_date"))) {
            list.add(alert(seq++, "warning", "合同到期", "合同即将到期：" + r.get("customerName") + "（剩余 " + r.get("daysLeft") + " 天）",
                    "合同到期日：" + r.get("expirationDate") + "，请及时联系家属续签", r.get("expirationDate"), r.get("customerName"), r.get("roomNo"), r.get("bedNo")));
        }
        // 6 欠费/逾期账单汇总
        Map<String, Object> bill = jdbc.queryForMap(
                "SELECT COALESCE(SUM(CASE WHEN due_date < CURDATE() THEN 1 ELSE 0 END),0) AS overdueCount, " +
                        "COALESCE(SUM(CASE WHEN due_date < CURDATE() THEN amount - paid_amount ELSE 0 END),0) AS overdueAmount, " +
                        "COALESCE(SUM(amount - paid_amount),0) AS receivable FROM finance_bill WHERE is_deleted = 0 AND status IN ('未支付','部分支付')");
        if (((Number) bill.get("overdueCount")).intValue() > 0) {
            list.add(alert(seq++, "danger", "费用催缴", "存在逾期未结清账单 " + bill.get("overdueCount") + " 笔",
                    "逾期欠费合计 ¥" + bill.get("overdueAmount") + "，待收合计 ¥" + bill.get("receivable") + "；请按分级催缴流程处理，注意不得停止照护服务",
                    null, null, null, null));
        }
        // 7 外出超期未归
        for (Map<String, Object> r : RowUtil.normalize(jdbc.queryForList(
                "SELECT o.id, o.customer_id AS customerId, c.customer_name AS customerName, c.room_no AS roomNo, b.bed_no AS bedNo, o.outgoingreason AS reason, o.expectedreturntime AS expectedReturnTime, DATEDIFF(CURDATE(), o.expectedreturntime) AS overdueDays " +
                        "FROM outward o JOIN customer c ON c.id = o.customer_id LEFT JOIN bed b ON b.id = c.bed_id WHERE o.is_deleted = 0 AND o.auditstatus = 1 AND o.executed_at IS NOT NULL AND o.actualreturntime IS NULL AND o.expectedreturntime < CURDATE() " +
                        "AND EXISTS (SELECT 1 FROM stay s WHERE s.customer_id = c.id AND s.status IN ('OUT','HOSPITAL')) ORDER BY o.expectedreturntime"))) {
            list.add(alert(seq++, "warning", "外出超期", "外出老人逾期未归：" + r.get("customerName"),
                    "外出事由：" + r.get("reason") + "，预计回院：" + r.get("expectedReturnTime") + "，已逾期 " + r.get("overdueDays") + " 天，请立即联系家属确认",
                    r.get("expectedReturnTime"), r.get("customerName"), r.get("roomNo"), r.get("bedNo")));
        }
        // 8 保留床位到期
        for (Map<String, Object> r : RowUtil.normalize(jdbc.queryForList(
                "SELECT h.id, h.customer_id AS customerId, c.customer_name AS customerName, c.room_no AS roomNo, h.hold_type AS holdType, h.end_date AS endDate, DATEDIFF(h.end_date, CURDATE()) AS daysLeft " +
                        "FROM bed_hold h JOIN customer c ON c.id = h.customer_id WHERE h.status IN ('生效中','已到期') AND h.end_date <= DATE_ADD(CURDATE(), INTERVAL 3 DAY) ORDER BY h.end_date"))) {
            list.add(alert(seq++, "warning", "保留床位", r.get("holdType") + "即将到期：" + r.get("customerName"),
                    "截止日期：" + r.get("endDate") + "（剩余 " + r.get("daysLeft") + " 天），请确认续费保留或释放床位",
                    r.get("endDate"), r.get("customerName"), r.get("roomNo"), null));
        }
        // 9 护理任务逾期
        for (Map<String, Object> r : RowUtil.normalize(jdbc.queryForList(
                "SELECT t.id, c.customer_name AS customerName, c.room_no AS roomNo, b.bed_no AS bedNo, t.title, t.assigned_name AS assignedName, t.due_time AS dueTime, TIMESTAMPDIFF(HOUR, t.due_time, NOW()) AS overdueHours " +
                        "FROM care_task t JOIN customer c ON c.id = t.customer_id LEFT JOIN bed b ON b.id = c.bed_id WHERE t.status = '待执行' AND t.due_time < NOW() " +
                        "AND EXISTS (SELECT 1 FROM stay s WHERE s.customer_id = c.id AND s.status IN ('IN_RESIDENCE','OUT','HOSPITAL')) ORDER BY t.due_time LIMIT 30"))) {
            list.add(alert(seq++, "danger", "护理任务", "护理任务逾期未完成：" + r.get("customerName") + " - " + r.get("title"),
                    "负责人：" + (r.get("assignedName") == null ? "未分配" : r.get("assignedName")) + "，截止时间：" + r.get("dueTime") + "，已逾期 " + r.get("overdueHours") + " 小时",
                    r.get("dueTime"), r.get("customerName"), r.get("roomNo"), r.get("bedNo")));
        }
        // 10 复评到期
        for (Map<String, Object> r : RowUtil.normalize(jdbc.queryForList(
                "SELECT a.customer_id AS customerId, c.customer_name AS customerName, c.room_no AS roomNo, a.next_assess_date AS nextAssessDate FROM admission_assessment a " +
                        "JOIN customer c ON c.id = a.customer_id WHERE c.is_deleted = 0 AND a.next_assess_date IS NOT NULL AND a.next_assess_date <= DATE_ADD(CURDATE(), INTERVAL 7 DAY) " +
                        "AND EXISTS (SELECT 1 FROM stay s WHERE s.customer_id = c.id AND s.status IN ('IN_RESIDENCE','OUT','HOSPITAL')) " +
                        "AND a.id = (SELECT MAX(a2.id) FROM admission_assessment a2 WHERE a2.customer_id = a.customer_id)"))) {
            list.add(alert(seq++, "warning", "护理复评", "护理复评即将到期/已到期：" + r.get("customerName"),
                    "计划复评日期：" + r.get("nextAssessDate"), r.get("nextAssessDate"), r.get("customerName"), r.get("roomNo"), null));
        }
        // 11 设备借用逾期
        for (Map<String, Object> r : RowUtil.normalize(jdbc.queryForList(
                "SELECT l.id, d.name AS deviceName, c.customer_name AS customerName, l.borrower_name AS borrowerName, l.expected_return_time AS expectedReturnTime " +
                        "FROM device_loan l JOIN device_asset d ON d.id = l.device_id LEFT JOIN customer c ON c.id = l.customer_id " +
                        "WHERE l.status = '借出' AND l.expected_return_time < NOW() ORDER BY l.expected_return_time"))) {
            list.add(alert(seq++, "warning", "设备借用", "设备借用逾期未归还：" + r.get("deviceName"),
                    "借用人：" + r.get("borrowerName") + "，应归还：" + r.get("expectedReturnTime"), r.get("expectedReturnTime"), r.get("customerName"), null, null));
        }
        // 12 应急物资
        for (Map<String, Object> s : RowUtil.normalize(jdbc.queryForList("SELECT * FROM emergency_supply"))) {
            int qty = ((Number) s.get("quantity")).intValue();
            int min = ((Number) s.get("min_quantity")).intValue();
            if (qty < min) {
                list.add(alert(seq++, "warning", "应急物资", "应急物资库存不足：" + s.get("name"), "当前 " + qty + " " + s.get("unit") + "，最低储备 " + min, null, null, null, null));
            }
            if (s.get("expiry_date") != null && String.valueOf(s.get("expiry_date")).length() >= 10) {
                String exp = String.valueOf(s.get("expiry_date")).substring(0, 10);
                long days = java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(), java.time.LocalDate.parse(exp));
                if (days < 0) list.add(alert(seq++, "danger", "应急物资", "应急物资已过期：" + s.get("name"), "有效期至 " + exp, exp, null, null, null));
                else if (days <= 30) list.add(alert(seq++, "warning", "应急物资", "应急物资即将过期：" + s.get("name"), "有效期至 " + exp + "，剩余 " + days + " 天", exp, null, null, null));
            }
        }
        // 13 服务工单
        for (Map<String, Object> r : RowUtil.normalize(jdbc.queryForList(
                "SELECT t.id, c.customer_name AS customerName, t.type, t.title, t.priority, t.status, t.create_time AS createTime, TIMESTAMPDIFF(HOUR, t.create_time, NOW()) AS hours " +
                        "FROM service_ticket t LEFT JOIN customer c ON c.id = t.customer_id WHERE t.status IN ('待处理','处理中') AND (t.priority = '紧急' OR t.create_time < DATE_SUB(NOW(), INTERVAL 24 HOUR)) ORDER BY t.id DESC LIMIT 20"))) {
            list.add(alert(seq++, "danger".equals("") ? "danger" : ("紧急".equals(r.get("priority")) ? "danger" : "warning"), "服务工单",
                    "服务工单待处理：" + r.get("type") + " - " + r.get("title"),
                    "客户：" + (r.get("customerName") == null ? "-" : r.get("customerName")) + "，状态：" + r.get("status") + "，已等待 " + r.get("hours") + " 小时",
                    r.get("createTime"), r.get("customerName"), null, null));
        }
        // 14 待审批特批/退费
        Integer pendingOverrides = jdbc.queryForObject("SELECT COUNT(*) FROM special_approval WHERE status = '待审批'", Integer.class);
        if (pendingOverrides != null && pendingOverrides > 0) {
            list.add(alert(seq++, "warning", "审批待办", "特殊特批待审批 " + pendingOverrides + " 项", "包括隔离超标、床位类型超标等特批申请，请院长/运营主管及时审批", null, null, null, null));
        }
        Integer pendingRefunds = jdbc.queryForObject("SELECT COUNT(*) FROM finance_refund WHERE status = '待审批'", Integer.class);
        if (pendingRefunds != null && pendingRefunds > 0) {
            list.add(alert(seq++, "warning", "审批待办", "退费申请待审批 " + pendingRefunds + " 项", "请院长/运营主管及时审批", null, null, null, null));
        }
        // 15 待签署知情同意
        Integer pendingConsents = jdbc.queryForObject("SELECT COUNT(*) FROM consent_form cf JOIN customer c ON c.id = cf.customer_id WHERE cf.status = '待签署' AND c.is_deleted = 0 "
                + "AND EXISTS (SELECT 1 FROM stay s WHERE s.customer_id = c.id AND s.status IN ('IN_RESIDENCE','OUT','HOSPITAL'))", Integer.class);
        if (pendingConsents != null && pendingConsents > 0) {
            list.add(alert(seq++, "info", "知情同意", "待签署知情同意书 " + pendingConsents + " 份", "请前台/社工协助家属完成签署并归档", null, null, null, null));
        }
        list.sort(Comparator.comparingInt(a -> switch (String.valueOf(a.get("level"))) {
            case "danger" -> 0;
            case "warning" -> 1;
            default -> 2;
        }));
        return list;
    }

    private Map<String, Object> alert(int id, String level, String category, String title, String content, Object time,
                                      Object customerName, Object roomNo, Object bedNo) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("level", level);
        m.put("category", category);
        m.put("title", title);
        m.put("content", content);
        m.put("time", time);
        m.put("customerName", customerName);
        m.put("roomNo", roomNo);
        m.put("bedNo", bedNo);
        return m;
    }

    public Map<String, Object> analytics() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("bedStatus", RowUtil.normalize(jdbc.queryForList(
                "SELECT service_status AS serviceStatus, COUNT(*) AS count FROM bed GROUP BY service_status")));
        result.put("bedSummary", jdbc.queryForMap(
                "SELECT COUNT(*) AS total, " +
                        "COALESCE(SUM(CASE WHEN bed_status = 1 AND service_status = 'NORMAL' AND is_active = 1 THEN 1 ELSE 0 END),0) AS available, " +
                        "COALESCE(SUM(CASE WHEN bed_status = 2 THEN 1 ELSE 0 END),0) AS occupied, " +
                        "COALESCE(SUM(CASE WHEN bed_status = 3 THEN 1 ELSE 0 END),0) AS outCount, " +
                        "COALESCE(SUM(CASE WHEN service_status IN ('CLEANING','DISINFECTING') THEN 1 ELSE 0 END),0) AS cleaning, " +
                        "COALESCE(SUM(CASE WHEN service_status IN ('MAINTENANCE','FAULT_PENDING') THEN 1 ELSE 0 END),0) AS maintenance, " +
                        "COALESCE(SUM(CASE WHEN service_status = 'DISABLED' OR is_active = 0 THEN 1 ELSE 0 END),0) AS disabled, " +
                        "COALESCE(SUM(CASE WHEN service_status = 'SCRAPPED' THEN 1 ELSE 0 END),0) AS scrapped FROM bed"));
        Map<String, Object> fault = new LinkedHashMap<>();
        fault.put("open", scalar("SELECT COUNT(*) FROM bed_fault WHERE is_deleted = 0 AND status NOT IN ('已完成','已报废')"));
        fault.put("thisMonth", scalar("SELECT COUNT(*) FROM bed_fault WHERE is_deleted = 0 AND DATE_FORMAT(report_time,'%Y-%m') = DATE_FORMAT(CURDATE(),'%Y-%m')"));
        fault.put("avgRepairHours", jdbc.queryForObject("SELECT ROUND(COALESCE(AVG(TIMESTAMPDIFF(MINUTE, report_time, repair_finish_time)),0)/60, 1) FROM bed_fault WHERE repair_finish_time IS NOT NULL", BigDecimal.class));
        fault.put("acceptanceRate", jdbc.queryForObject("SELECT CASE WHEN COUNT(*) = 0 THEN 100 ELSE ROUND(SUM(CASE WHEN status = '已完成' THEN 1 ELSE 0 END) * 100 / COUNT(*), 1) END FROM bed_fault WHERE status IN ('已完成','已报废')", BigDecimal.class));
        fault.put("repeatedBeds", RowUtil.normalize(jdbc.queryForList(
                "SELECT b.room_no AS roomNo, b.bed_no AS bedNo, COUNT(*) AS faultCount FROM bed_fault f JOIN bed b ON b.id = f.bed_id WHERE f.is_deleted = 0 AND f.report_time >= DATE_SUB(NOW(), INTERVAL 90 DAY) GROUP BY b.id, b.room_no, b.bed_no HAVING COUNT(*) >= 2")));
        result.put("fault", fault);
        result.put("cleaning", jdbc.queryForMap(
                "SELECT COALESCE(SUM(CASE WHEN status IN ('待执行','待验收','不合格') THEN 1 ELSE 0 END),0) AS pending, " +
                        "ROUND(COALESCE(AVG(CASE WHEN status = '合格' THEN TIMESTAMPDIFF(MINUTE, start_time, inspect_time) END),0)/60, 1) AS avgTurnaroundHours FROM bed_cleaning_record"));
        result.put("isolation", jdbc.queryForMap(
                "SELECT (SELECT COUNT(*) FROM room WHERE isolation_level <> 'NONE') AS isolationRooms, " +
                        "(SELECT COUNT(*) FROM isolation_assessment WHERE status = '隔离中') AS activeIsolation, " +
                        "(SELECT COUNT(*) FROM customer c JOIN stay s ON s.customer_id = c.id AND s.status IN ('IN_RESIDENCE','OUT','HOSPITAL') WHERE c.is_deleted = 0 AND c.isolation_type IS NOT NULL) AS isolatedCustomers"));
        result.put("isolationByType", RowUtil.normalize(jdbc.queryForList(
                "SELECT isolation_type AS isolationType, COUNT(*) AS count FROM isolation_assessment WHERE status = '隔离中' GROUP BY isolation_type")));
        result.put("care", jdbc.queryForMap(
                "SELECT COALESCE(SUM(CASE WHEN status = '待执行' AND due_time < NOW() THEN 1 ELSE 0 END),0) AS overdueTasks, " +
                        "COALESCE(SUM(CASE WHEN status = '待执行' THEN 1 ELSE 0 END),0) AS pendingTasks, " +
                        "COALESCE(SUM(CASE WHEN status = '已完成' AND DATE_FORMAT(complete_time,'%Y-%m') = DATE_FORMAT(CURDATE(),'%Y-%m') THEN 1 ELSE 0 END),0) AS completedThisMonth FROM care_task"));
        result.put("finance", jdbc.queryForMap(
                "SELECT COALESCE(SUM(amount - paid_amount),0) AS receivable, COALESCE(SUM(CASE WHEN due_date < CURDATE() THEN 1 ELSE 0 END),0) AS overdueBills, " +
                        "(SELECT COUNT(*) FROM finance_refund WHERE status = '待审批') AS pendingRefunds FROM finance_bill WHERE is_deleted = 0 AND status IN ('未支付','部分支付')"));
        result.put("service", jdbc.queryForMap(
                "SELECT ROUND(COALESCE(AVG(satisfaction),0),2) AS avgSatisfaction, COALESCE(SUM(CASE WHEN status IN ('待处理','处理中') THEN 1 ELSE 0 END),0) AS openTickets, " +
                        "COALESCE(SUM(CASE WHEN follow_up_time IS NOT NULL THEN 1 ELSE 0 END),0) AS followUpCount FROM service_ticket"));
        result.put("devices", jdbc.queryForMap(
                "SELECT (SELECT COUNT(*) FROM device_loan WHERE status = '借出') AS activeLoans, " +
                        "(SELECT COUNT(*) FROM device_loan WHERE status = '借出' AND expected_return_time < NOW()) AS overdueLoans, " +
                        "(SELECT COUNT(*) FROM emergency_supply WHERE quantity < min_quantity) AS lowStockSupplies, " +
                        "(SELECT COUNT(*) FROM emergency_supply WHERE expiry_date IS NOT NULL AND expiry_date <= DATE_ADD(CURDATE(), INTERVAL 30 DAY)) AS expiringSupplies"));
        result.put("emergency", jdbc.queryForMap(
                "SELECT (SELECT COUNT(*) FROM emergency_plan WHERE status = '启用') AS activePlans, " +
                        "(SELECT COUNT(*) FROM emergency_drill WHERE DATE_FORMAT(drill_date,'%Y') = DATE_FORMAT(CURDATE(),'%Y')) AS drillsThisYear, " +
                        "(SELECT COUNT(*) FROM emergency_event WHERE status = '处置中') AS activeEvents, " +
                        "(SELECT COUNT(*) FROM offline_record WHERE status = '待同步') AS offlinePending, " +
                        "(SELECT COUNT(*) FROM backup_record WHERE restore_tested = 1) AS restoreTestedCount"));
        result.put("turnover", RowUtil.normalizeOne(jdbc.queryForMap(
                "SELECT ROUND(COALESCE(AVG(DATEDIFF(end_date, start_date)),0),1) AS avgStayDays, " +
                        "(SELECT COUNT(*) FROM stay s JOIN customer c ON c.id = s.customer_id AND c.is_deleted = 0 WHERE s.actual_checkin_date IS NOT NULL AND DATE_FORMAT(s.actual_checkin_date,'%Y-%m') = DATE_FORMAT(CURDATE(),'%Y-%m')) AS checkinsThisMonth, " +
                        "(SELECT COUNT(*) FROM stay WHERE status IN ('DISCHARGED','DEAD') AND actual_checkout_date IS NOT NULL AND DATE_FORMAT(actual_checkout_date,'%Y-%m') = DATE_FORMAT(CURDATE(),'%Y-%m')) AS checkoutsThisMonth " +
                        "FROM beddetails WHERE end_date IS NOT NULL AND is_deleted = 1 AND end_date >= DATE_SUB(CURDATE(), INTERVAL 180 DAY)")));
        result.put("alertCount", alerts().size());
        result.put("predictive", RowUtil.normalize(jdbc.queryForList(
                "SELECT b.room_no AS roomNo, b.bed_no AS bedNo, COUNT(*) AS faultCount FROM bed_fault f JOIN bed b ON b.id = f.bed_id " +
                        "WHERE f.is_deleted = 0 AND f.report_time >= DATE_SUB(NOW(), INTERVAL 90 DAY) GROUP BY b.id, b.room_no, b.bed_no HAVING COUNT(*) >= 2")));
        return RowUtil.normalize(java.util.List.of(result)).get(0);
    }

    private Integer scalar(String sql) {
        Integer v = jdbc.queryForObject(sql, Integer.class);
        return v == null ? 0 : v;
    }
}
