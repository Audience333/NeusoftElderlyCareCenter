package com.neusoft.elderlycare.service;

import com.neusoft.elderlycare.common.BusinessException;
import com.neusoft.elderlycare.common.RowUtil;
import com.neusoft.elderlycare.util.UserContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 运营优化：评估/风险标签/护理计划/任务/交接班/排班/合同/价格/知情同意/家属授权/探视限制/工单回访
 */
@Service
public class OpsCareService {

    private final JdbcTemplate jdbc;
    private final BedOpsService bedOpsService;
    private final NurseService nurseService;
    private final CareExecutionService careExecutionService;
    private final StayService stayService;

    public OpsCareService(JdbcTemplate jdbc, BedOpsService bedOpsService, NurseService nurseService,
                          CareExecutionService careExecutionService, StayService stayService) {
        this.jdbc = jdbc;
        this.bedOpsService = bedOpsService;
        this.nurseService = nurseService;
        this.careExecutionService = careExecutionService;
        this.stayService = stayService;
    }

    public List<Map<String, Object>> levels() {
        return RowUtil.normalize(jdbc.queryForList("SELECT id, level_name AS levelName FROM nurselevel WHERE (is_deleted IS NULL OR is_deleted = 0) ORDER BY id"));
    }

    // ===================== 评估与复评 =====================
    public List<Map<String, Object>> assessments(String customerName) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT a.id, a.customer_id AS customerId, c.customer_name AS customerName, COALESCE(a.assess_type,'入院') AS assessType, a.assess_date AS assessDate, " +
                        "a.elder_name AS elderName, a.age, a.selfcare_score AS selfcareScore, a.cognition_score AS cognitionScore, a.mobility_score AS mobilityScore, " +
                        "a.risk_score AS riskScore, a.fall_risk AS fallRisk, a.pressure_risk AS pressureRisk, a.swallow_risk AS swallowRisk, a.wander_risk AS wanderRisk, " +
                        "a.result_level_id AS resultLevelId, a.result_level_name AS resultLevelName, a.suggestion, a.next_assess_date AS nextAssessDate, " +
                        "a.assessor_name AS assessorName, a.create_time AS createTime FROM admission_assessment a JOIN customer c ON c.id = a.customer_id " +
                        "WHERE c.is_deleted = 0 AND (a.is_deleted IS NULL OR a.is_deleted = 0) ");
        if (StringUtils.hasText(customerName)) { sql.append(" AND c.customer_name LIKE ? "); args.add("%" + customerName.trim() + "%"); }
        sql.append(" ORDER BY a.id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> saveAssessment(Map<String, Object> body) {
        Integer id = toInt(body.get("id"));
        Integer customerId = toInt(body.get("customerId"));
        if (customerId == null) throw new BusinessException(400, "请选择评估客户");
        List<Map<String, Object>> custs = jdbc.queryForList("SELECT * FROM customer WHERE id = ? AND is_deleted = 0", customerId);
        if (custs.isEmpty()) throw new BusinessException(404, "客户不存在");
        if (jdbc.queryForList("SELECT id FROM stay WHERE customer_id = ? AND status IN ('IN_RESIDENCE','OUT','HOSPITAL') ORDER BY id DESC LIMIT 1", customerId).isEmpty()) {
            throw new BusinessException(400, "该客户当前不在住，不能进行在住评估");
        }
        Map<String, Object> customer = custs.get(0);
        String type = StringUtils.hasText(text(body.get("assessType"))) ? text(body.get("assessType")) : "定期";
        LocalDate assessDate = parseDate(body.get("assessDate"));
        if (assessDate == null) assessDate = LocalDate.now();
        Integer levelId = toInt(body.get("resultLevelId"));
        String levelName = null;
        if (levelId != null) {
            List<String> names = jdbc.queryForList("SELECT level_name FROM nurselevel WHERE id = ?", String.class, levelId);
            if (names.isEmpty()) throw new BusinessException(404, "护理级别不存在");
            levelName = names.get(0);
        }
        UserContext.LoginUser user = UserContext.require();
        String suggestion = text(body.get("suggestion"));
        if (id != null) {
            jdbc.update("UPDATE admission_assessment SET customer_id=?, elder_name=?, age=?, assess_type=?, assess_date=?, selfcare_score=?, cognition_score=?, mobility_score=?, risk_score=?, fall_risk=?, pressure_risk=?, swallow_risk=?, wander_risk=?, result_level_id=?, result_level_name=?, suggestion=?, next_assess_date=?, assessor_name=? WHERE id=?",
                    customerId, customer.get("customer_name"), customer.get("customer_age"), type, assessDate, safeInt(body.get("selfcareScore")), safeInt(body.get("cognitionScore")),
                    safeInt(body.get("mobilityScore")), safeInt(body.get("riskScore")), text(body.get("fallRisk")), text(body.get("pressureRisk")),
                    text(body.get("swallowRisk")), text(body.get("wanderRisk")), levelId, levelName, suggestion, parseDate(body.get("nextAssessDate")), user.getNickname(), id);
        } else {
            jdbc.update("INSERT INTO admission_assessment(customer_id, elder_name, age, assess_type, assess_date, selfcare_score, cognition_score, mobility_score, risk_score, fall_risk, pressure_risk, swallow_risk, wander_risk, result_level_id, result_level_name, suggestion, next_assess_date, assessor_id, assessor_name) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                    customerId, customer.get("customer_name"), customer.get("customer_age"), type, assessDate, safeInt(body.get("selfcareScore")), safeInt(body.get("cognitionScore")),
                    safeInt(body.get("mobilityScore")), safeInt(body.get("riskScore")), text(body.get("fallRisk")), text(body.get("pressureRisk")),
                    text(body.get("swallowRisk")), text(body.get("wanderRisk")), levelId, levelName, suggestion, parseDate(body.get("nextAssessDate")), user.getId(), user.getNickname());
            id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        }
        if (isTrue(body.get("applyLevel")) && levelId != null) {
            // 统一走护理级别变更服务：记录变更单、同步入住周期，不删除已购权益
            nurseService.setCustomerLevel(customerId, levelId);
            bedOpsService.notifyFamily(customerId, "护理级别", "护理级别调整通知", "经复评，老人护理级别已调整为【" + levelName + "】，原有已购未用完的护理项目继续有效至到期，如有疑问请联系中心。");
        }
        final int savedId = id;
        return assessments(null).stream().filter(a -> Integer.valueOf(savedId).equals(a.get("id"))).findFirst().orElse(null);
    }

    // ===================== 风险标签 =====================
    public List<Map<String, Object>> careTags(Integer customerId) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder("SELECT t.id, t.customer_id AS customerId, c.customer_name AS customerName, t.tag_name AS tagName, t.tag_level AS tagLevel, t.remark, t.create_time AS createTime FROM customer_care_tag t JOIN customer c ON c.id = t.customer_id WHERE t.is_active = 1 AND c.is_deleted = 0 ");
        if (customerId != null) { sql.append(" AND t.customer_id = ? "); args.add(customerId); }
        sql.append(" ORDER BY t.id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> saveCareTag(Map<String, Object> body) {
        Integer customerId = toInt(body.get("customerId"));
        String name = text(body.get("tagName"));
        if (customerId == null || !StringUtils.hasText(name)) throw new BusinessException(400, "请选择客户并填写风险标签");
        jdbc.update("INSERT INTO customer_care_tag(customer_id, tag_name, tag_level, remark, create_by) VALUES(?,?,?,?,?)",
                customerId, name, StringUtils.hasText(text(body.get("tagLevel"))) ? text(body.get("tagLevel")) : "中", text(body.get("remark")), UserContext.require().getId());
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        return careTags(null).stream().filter(t -> Integer.valueOf(id).equals(t.get("id"))).findFirst().orElse(null);
    }

    public void deleteCareTag(Integer id) {
        jdbc.update("UPDATE customer_care_tag SET is_active = 0 WHERE id = ?", id);
    }

    // ===================== 护理计划 =====================
    public List<Map<String, Object>> carePlans(Integer customerId) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT p.id, p.customer_id AS customerId, c.customer_name AS customerName, p.plan_name AS planName, p.goal, p.level_id AS levelId, " +
                        "l.level_name AS levelName, p.status, p.remark, p.create_time AS createTime FROM care_plan p JOIN customer c ON c.id = p.customer_id " +
                        "LEFT JOIN nurselevel l ON l.id = p.level_id WHERE c.is_deleted = 0 ");
        if (customerId != null) { sql.append(" AND p.customer_id = ? "); args.add(customerId); }
        sql.append(" ORDER BY p.id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> saveCarePlan(Map<String, Object> body) {
        Integer id = toInt(body.get("id"));
        Integer customerId = toInt(body.get("customerId"));
        String planName = text(body.get("planName"));
        if (customerId == null || !StringUtils.hasText(planName)) throw new BusinessException(400, "请选择客户并填写护理计划名称");
        Integer levelId = toInt(body.get("levelId"));
        String status = StringUtils.hasText(text(body.get("status"))) ? text(body.get("status")) : "生效中";
        if (id != null) {
            jdbc.update("UPDATE care_plan SET plan_name=?, goal=?, level_id=?, status=?, remark=? WHERE id=?", planName, text(body.get("goal")), levelId, status, text(body.get("remark")), id);
        } else {
            jdbc.update("INSERT INTO care_plan(customer_id, plan_name, goal, level_id, status, remark, created_by) VALUES(?,?,?,?,?,?,?)",
                    customerId, planName, text(body.get("goal")), levelId, status, text(body.get("remark")), UserContext.require().getId());
            id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        }
        final int savedId = id;
        return carePlans(null).stream().filter(p -> Integer.valueOf(savedId).equals(p.get("id"))).findFirst().orElse(null);
    }

    // ===================== 护理任务与交接班 =====================
    public List<Map<String, Object>> careTasks(String status, String customerName) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT t.id, t.customer_id AS customerId, c.customer_name AS customerName, c.room_no AS roomNo, b.bed_no AS bedNo, t.task_type AS taskType, " +
                        "t.title, t.due_time AS dueTime, t.assigned_user_id AS assignedUserId, t.assigned_name AS assignedName, t.status, " +
                        "t.complete_time AS completeTime, t.complete_remark AS completeRemark, t.create_time AS createTime, " +
                        "CASE WHEN t.status = '待执行' AND t.due_time < NOW() THEN 1 ELSE 0 END AS overdue " +
                        "FROM care_task t JOIN customer c ON c.id = t.customer_id LEFT JOIN bed b ON b.id = c.bed_id WHERE c.is_deleted = 0 ");
        if (StringUtils.hasText(status)) { sql.append(" AND t.status = ? "); args.add(status.trim()); }
        if (StringUtils.hasText(customerName)) { sql.append(" AND c.customer_name LIKE ? "); args.add("%" + customerName.trim() + "%"); }
        sql.append(" ORDER BY t.status = '已完成', t.due_time ASC, t.id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> saveTask(Map<String, Object> body) {
        Integer customerId = toInt(body.get("customerId"));
        String title = text(body.get("title"));
        String dueTime = normalizeDateTime(text(body.get("dueTime")));
        if (customerId == null || !StringUtils.hasText(title) || !StringUtils.hasText(dueTime)) throw new BusinessException(400, "请填写客户、任务标题和截止时间");
        Map<String, Object> stay = stayService.findInHouseStay(customerId);
        if (stay == null) throw new BusinessException(400, "该客户当前不在住，不能创建护理任务");
        Integer assignedId = toInt(body.get("assignedUserId"));
        String assignedName = null;
        if (assignedId != null) {
            List<String> names = jdbc.queryForList("SELECT nickname FROM `user` WHERE id = ? AND is_deleted = 0", String.class, assignedId);
            if (names.isEmpty()) throw new BusinessException(404, "任务负责人不存在");
            assignedName = names.get(0);
        }
        Integer entitlementId = toInt(body.get("entitlementId"));
        int quantity = toInt(body.get("quantity")) == null ? 1 : Math.max(toInt(body.get("quantity")), 1);
        if (entitlementId != null) {
            Integer cnt = jdbc.queryForObject("SELECT COUNT(*) FROM customernurseitem WHERE id = ? AND custormer_id = ? AND (is_deleted IS NULL OR is_deleted = 0) AND status = 'ACTIVE'",
                    Integer.class, entitlementId, customerId);
            if (cnt == null || cnt == 0) throw new BusinessException(400, "关联的护理权益不存在、已失效或不属于该客户");
        }
        jdbc.update("INSERT INTO care_task(customer_id, task_type, title, due_time, assigned_user_id, assigned_name, create_by, stay_id, entitlement_id, quantity) VALUES(?,?,?,?,?,?,?,?,?,?)",
                customerId, StringUtils.hasText(text(body.get("taskType"))) ? text(body.get("taskType")) : "其他", title, dueTime, assignedId, assignedName,
                UserContext.require().getId(), ((Number) stay.get("id")).longValue(), entitlementId, quantity);
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        return careTasks(null, null).stream().filter(t -> Integer.valueOf(id).equals(t.get("id"))).findFirst().orElse(null);
    }

    /** 完成护理任务：若任务关联了护理权益，则同步生成护理记录、扣减次数并校验有效期/频次（同一事务） */
    @org.springframework.transaction.annotation.Transactional
    public Map<String, Object> completeTask(Integer id, Map<String, Object> body) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM care_task WHERE id = ? FOR UPDATE", id);
        if (rows.isEmpty()) throw new BusinessException(404, "任务不存在");
        Map<String, Object> task = rows.get(0);
        if (!"待执行".equals(String.valueOf(task.get("status")))) throw new BusinessException(400, "任务不存在或已处理");
        String remark = text(body.get("completeRemark"));
        if (task.get("entitlement_id") != null) {
            Long entId = ((Number) task.get("entitlement_id")).longValue();
            int qty = task.get("quantity") == null ? 1 : ((Number) task.get("quantity")).intValue();
            UserContext.LoginUser op = UserContext.require();
            careExecutionService.executeCore(entId, qty, java.time.LocalDateTime.now(),
                    "护理任务执行：" + task.get("title") + (remark == null ? "" : "；" + remark), op.getId(), id.longValue(), false);
        }
        int affected = jdbc.update("UPDATE care_task SET status = '已完成', complete_time = NOW(), complete_remark = ? WHERE id = ? AND status = '待执行'", remark, id);
        if (affected == 0) throw new BusinessException(400, "任务不存在或已处理");
        return careTasks(null, null).stream().filter(t -> Integer.valueOf(id).equals(t.get("id"))).findFirst().orElse(null);
    }

    public Map<String, Object> cancelTask(Integer id) {
        int affected = jdbc.update("UPDATE care_task SET status = '已取消' WHERE id = ? AND status = '待执行'", id);
        if (affected == 0) throw new BusinessException(400, "任务不存在或已处理");
        return careTasks(null, null).stream().filter(t -> Integer.valueOf(id).equals(t.get("id"))).findFirst().orElse(null);
    }

    public List<Map<String, Object>> handovers() {
        return RowUtil.normalize(jdbc.queryForList(
                "SELECT id, shift_date AS shiftDate, shift_name AS shiftName, from_name AS fromName, to_name AS toName, content, unresolved, create_time AS createTime " +
                        "FROM shift_handover ORDER BY id DESC LIMIT 100"));
    }

    public Map<String, Object> saveHandover(Map<String, Object> body) {
        LocalDate date = parseDate(body.get("shiftDate"));
        if (date == null) date = LocalDate.now();
        String shift = StringUtils.hasText(text(body.get("shiftName"))) ? text(body.get("shiftName")) : "早班";
        String content = text(body.get("content"));
        if (!StringUtils.hasText(content)) throw new BusinessException(400, "请填写交接班内容");
        UserContext.LoginUser user = UserContext.require();
        Integer toId = toInt(body.get("toUserId"));
        String toName = text(body.get("toName"));
        if (toId != null) {
            List<String> names = jdbc.queryForList("SELECT nickname FROM `user` WHERE id = ?", String.class, toId);
            if (names.isEmpty()) throw new BusinessException(404, "接班人员不存在");
            toName = names.get(0);
        }
        jdbc.update("INSERT INTO shift_handover(shift_date, shift_name, from_user_id, from_name, to_user_id, to_name, content, unresolved) VALUES(?,?,?,?,?,?,?,?)",
                date, shift, user.getId(), user.getNickname(), toId, toName, content, text(body.get("unresolved")));
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        return handovers().stream().filter(h -> Integer.valueOf(id).equals(h.get("id"))).findFirst().orElse(null);
    }

    public List<Map<String, Object>> schedules(String workDate) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder("SELECT s.id, s.staff_id AS staffId, COALESCE(s.staff_name, u.nickname) AS staffName, u.role_id AS roleId, s.work_date AS workDate, s.shift_name AS shiftName, s.remark, s.create_time AS createTime FROM staff_schedule s LEFT JOIN `user` u ON u.id = s.staff_id WHERE 1=1 ");
        if (StringUtils.hasText(workDate)) { sql.append(" AND s.work_date = ? "); args.add(workDate.trim()); }
        sql.append(" ORDER BY s.work_date DESC, FIELD(s.shift_name,'早班','中班','夜班','休息'), s.id");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> saveSchedule(Map<String, Object> body) {
        Integer staffId = toInt(body.get("staffId"));
        LocalDate date = parseDate(body.get("workDate"));
        String shift = text(body.get("shiftName"));
        if (staffId == null || date == null || !List.of("早班", "中班", "夜班", "休息").contains(shift)) throw new BusinessException(400, "请选择员工、日期和班次");
        List<String> names = jdbc.queryForList("SELECT nickname FROM `user` WHERE id = ? AND is_deleted = 0", String.class, staffId);
        if (names.isEmpty()) throw new BusinessException(404, "员工不存在");
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM staff_schedule WHERE staff_id = ? AND work_date = ?", Integer.class, staffId, date);
        if (exists != null && exists > 0) throw new BusinessException(400, "该员工当天已有排班，请直接修改或删除原排班");
        jdbc.update("INSERT INTO staff_schedule(staff_id, staff_name, work_date, shift_name, remark, create_by) VALUES(?,?,?,?,?,?)",
                staffId, names.get(0), date, shift, text(body.get("remark")), UserContext.require().getId());
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        return schedules(null).stream().filter(s -> Integer.valueOf(id).equals(s.get("id"))).findFirst().orElse(null);
    }

    public void deleteSchedule(Integer id) {
        int affected = jdbc.update("DELETE FROM staff_schedule WHERE id = ?", id);
        if (affected == 0) throw new BusinessException(404, "排班记录不存在");
    }

    public List<Map<String, Object>> staffOptions() {
        return RowUtil.normalize(jdbc.queryForList(
                "SELECT u.id, u.nickname AS nickname, u.username, r.name AS roleName FROM `user` u LEFT JOIN role r ON r.id = u.role_id "
                        + "WHERE u.is_deleted = 0 AND u.role_id NOT IN (3, 12, 13) ORDER BY u.id"));
    }

    // ===================== 价格与合同 =====================
    public List<Map<String, Object>> priceRules() {
        return RowUtil.normalize(jdbc.queryForList(
                "SELECT id, room_type AS roomType, daily_rate AS dailyRate, monthly_rate AS monthlyRate, deposit, effective_date AS effectiveDate, status, remark FROM price_rule ORDER BY id"));
    }

    public Map<String, Object> savePriceRule(Map<String, Object> body) {
        Integer id = toInt(body.get("id"));
        String roomType = text(body.get("roomType"));
        if (!StringUtils.hasText(roomType)) throw new BusinessException(400, "请填写房间类型");
        BigDecimal daily = decimal(body.get("dailyRate"));
        BigDecimal monthly = decimal(body.get("monthlyRate"));
        BigDecimal deposit = decimal(body.get("deposit"));
        LocalDate eff = parseDate(body.get("effectiveDate"));
        if (eff == null) eff = LocalDate.now();
        String status = StringUtils.hasText(text(body.get("status"))) ? text(body.get("status")) : "启用";
        if (id != null) {
            jdbc.update("UPDATE price_rule SET room_type=?, daily_rate=?, monthly_rate=?, deposit=?, effective_date=?, status=?, remark=? WHERE id=?", roomType, daily, monthly, deposit, eff, status, text(body.get("remark")), id);
        } else {
            jdbc.update("INSERT INTO price_rule(room_type, daily_rate, monthly_rate, deposit, effective_date, status, remark) VALUES(?,?,?,?,?,?,?)", roomType, daily, monthly, deposit, eff, status, text(body.get("remark")));
            id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        }
        final int savedId = id;
        return priceRules().stream().filter(p -> Integer.valueOf(savedId).equals(p.get("id"))).findFirst().orElse(null);
    }

    public Map<String, Object> quote(Map<String, Object> body) {
        LocalDate start = parseDate(body.get("startDate"));
        LocalDate end = parseDate(body.get("endDate"));
        if (start == null || end == null || end.isBefore(start)) throw new BusinessException(400, "请选择正确的起止日期");
        long days = ChronoUnit.DAYS.between(start, end) + 1;
        BigDecimal daily = decimal(body.get("dailyRate"));
        BigDecimal monthly = decimal(body.get("monthlyRate"));
        if (daily.compareTo(BigDecimal.ZERO) <= 0 && monthly.compareTo(BigDecimal.ZERO) > 0) {
            daily = monthly.divide(BigDecimal.valueOf(30), 2, RoundingMode.HALF_UP);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("days", days);
        result.put("dailyRate", daily);
        result.put("amount", daily.multiply(BigDecimal.valueOf(days)).setScale(2, RoundingMode.HALF_UP));
        return result;
    }

    public List<Map<String, Object>> contracts(String customerName, String status) {
        jdbc.update("UPDATE contract SET status = '已到期' WHERE status = '生效中' AND end_date < CURDATE()");
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT ct.id, ct.customer_id AS customerId, c.customer_name AS customerName, c.room_no AS roomNo, b.bed_no AS bedNo, ct.contract_no AS contractNo, " +
                        "ct.start_date AS startDate, ct.end_date AS endDate, ct.monthly_fee AS monthlyFee, ct.deposit, ct.status, ct.sign_date AS signDate, ct.remark, " +
                        "ct.version, ct.prev_id AS prevId, ct.terminated_at AS terminatedAt, " +
                        "DATEDIFF(ct.end_date, CURDATE()) AS daysLeft FROM contract ct JOIN customer c ON c.id = ct.customer_id LEFT JOIN bed b ON b.id = c.bed_id " +
                        "WHERE c.is_deleted = 0 ");
        if (StringUtils.hasText(customerName)) { sql.append(" AND c.customer_name LIKE ? "); args.add("%" + customerName.trim() + "%"); }
        if (StringUtils.hasText(status)) { sql.append(" AND ct.status = ? "); args.add(status.trim()); }
        sql.append(" ORDER BY ct.end_date ASC, ct.id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> saveContract(Map<String, Object> body) {
        Integer id = toInt(body.get("id"));
        Integer customerId = toInt(body.get("customerId"));
        if (customerId == null) throw new BusinessException(400, "请选择合同客户");
        LocalDate start = parseDate(body.get("startDate"));
        LocalDate end = parseDate(body.get("endDate"));
        if (start == null || end == null || end.isBefore(start)) throw new BusinessException(400, "请选择正确的合同起止日期");
        BigDecimal monthly = decimal(body.get("monthlyFee"));
        BigDecimal deposit = decimal(body.get("deposit"));
        String status = StringUtils.hasText(text(body.get("status"))) ? text(body.get("status")) : "生效中";
        if (id != null) {
            jdbc.update("UPDATE contract SET customer_id=?, start_date=?, end_date=?, monthly_fee=?, deposit=?, status=?, sign_date=?, remark=? WHERE id=?",
                    customerId, start, end, monthly, deposit, status, parseDate(body.get("signDate")), text(body.get("remark")), id);
        } else {
            String no = StringUtils.hasText(text(body.get("contractNo"))) ? text(body.get("contractNo")) : "HT" + System.currentTimeMillis() / 1000;
            jdbc.update("INSERT INTO contract(customer_id, contract_no, start_date, end_date, monthly_fee, deposit, status, sign_date, remark) VALUES(?,?,?,?,?,?,?,?,?)",
                    customerId, no, start, end, monthly, deposit, status, parseDate(body.get("signDate")), text(body.get("remark")));
            id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        }
        stayService.syncCheckoutDate(customerId, end);
        jdbc.update("UPDATE stay SET contract_id = ? WHERE customer_id = ? AND status IN ('RESERVED','IN_RESIDENCE','OUT','HOSPITAL')", id, customerId);
        final int savedId = id;
        return contracts(null, null).stream().filter(c -> Integer.valueOf(savedId).equals(c.get("id"))).findFirst().orElse(null);
    }

    /** 合同续签：新增一条新版本合同（version+1, prev_id=原合同），原合同标记“已续签”，不再覆盖历史条款 */
    @org.springframework.transaction.annotation.Transactional
    public Map<String, Object> renewContract(Integer id, Map<String, Object> body) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM contract WHERE id = ?", id);
        if (rows.isEmpty()) throw new BusinessException(404, "合同不存在");
        Map<String, Object> ct = rows.get(0);
        LocalDate newEnd = parseDate(body.get("endDate"));
        if (newEnd == null || newEnd.isBefore(LocalDate.now())) throw new BusinessException(400, "请选择不早于今天的续签到期日");
        LocalDate oldEnd = ct.get("end_date") == null ? null : LocalDate.parse(String.valueOf(ct.get("end_date")).substring(0, 10));
        LocalDate newStart = oldEnd == null ? LocalDate.now() : oldEnd.plusDays(1);
        if (newStart.isAfter(newEnd)) newStart = LocalDate.now();
        BigDecimal monthly = body.get("monthlyFee") == null ? decimal(ct.get("monthly_fee")) : decimal(body.get("monthlyFee"));
        int version = ct.get("version") == null ? 1 : ((Number) ct.get("version")).intValue();
        Integer customerId = ((Number) ct.get("customer_id")).intValue();
        jdbc.update("UPDATE contract SET status = '已续签', terminated_at = NOW() WHERE id = ?", id);
        jdbc.update("INSERT INTO contract(customer_id, contract_no, start_date, end_date, monthly_fee, deposit, status, sign_date, remark, version, prev_id) VALUES(?,?,?,?,?,?, '生效中', CURDATE(), ?, ?, ?)",
                customerId, ct.get("contract_no") + "-R" + (version + 1), newStart, newEnd, monthly, ct.get("deposit"),
                "续签自合同 #" + id + "（第 " + (version + 1) + " 版）", version + 1, id);
        Integer newId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        stayService.syncCheckoutDate(customerId, newEnd);
        jdbc.update("UPDATE stay SET contract_id = ? WHERE customer_id = ? AND status IN ('RESERVED','IN_RESIDENCE','OUT','HOSPITAL')", newId, customerId);
        bedOpsService.notifyFamily(customerId, "合同续签", "合同续签通知", "老人合同已续签至 " + newEnd + "，月费用 ¥" + monthly + "。");
        final int savedId = newId;
        return contracts(null, null).stream().filter(c -> Integer.valueOf(savedId).equals(c.get("id"))).findFirst().orElse(null);
    }

    // ===================== 家属联系人、知情同意、探视限制 =====================
    public List<Map<String, Object>> familyContacts(Integer customerId) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT fc.id, fc.user_id AS userId, u.username, u.nickname, u.phone_number AS phoneNumber, fc.customer_id AS customerId, c.customer_name AS customerName, " +
                        "fc.relation, fc.authorized_pickup AS authorizedPickup, fc.is_emergency_contact AS isEmergencyContact, fc.priority, fc.create_time AS createTime " +
                        "FROM family_customer fc JOIN `user` u ON u.id = fc.user_id JOIN customer c ON c.id = fc.customer_id WHERE c.is_deleted = 0 ");
        if (customerId != null) { sql.append(" AND fc.customer_id = ? "); args.add(customerId); }
        sql.append(" ORDER BY fc.customer_id, fc.priority ASC, fc.id");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> saveFamilyContact(Map<String, Object> body) {
        Integer customerId = toInt(body.get("customerId"));
        String username = text(body.get("username"));
        if (customerId == null || !StringUtils.hasText(username)) throw new BusinessException(400, "请选择客户并填写家属账号");
        List<Map<String, Object>> users = jdbc.queryForList("SELECT * FROM `user` WHERE username = ? AND is_deleted = 0", username);
        if (users.isEmpty()) throw new BusinessException(404, "家属账号不存在，请先在基础数据维护中创建");
        Integer roleId = users.get(0).get("role_id") == null ? null : ((Number) users.get(0).get("role_id")).intValue();
        // 只允许绑定家属/监护人（3）或老人本人（13）门户账号，员工账号不得绑定为家属
        if (roleId == null || (roleId != 3 && roleId != 13)) {
            throw new BusinessException(400, "只能绑定“家属/监护人”或“老人本人”门户账号，员工账号不能作为家属绑定");
        }
        Integer userId = ((Number) users.get(0).get("id")).intValue();
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM family_customer WHERE user_id = ? AND customer_id = ?", Integer.class, userId, customerId);
        if (count != null && count > 0) throw new BusinessException(400, "该家属账号已绑定此客户");
        jdbc.update("INSERT INTO family_customer(user_id, customer_id, relation, is_default, authorized_pickup, is_emergency_contact, priority) VALUES(?,?,?,0,?,?,?)",
                userId, customerId, text(body.get("relation")), isTrue(body.get("authorizedPickup")) ? 1 : 0, isTrue(body.get("isEmergencyContact")) ? 1 : 0, body.get("priority") == null ? 1 : toInt(body.get("priority")));
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        return familyContacts(null).stream().filter(c -> Integer.valueOf(id).equals(c.get("id"))).findFirst().orElse(null);
    }

    public Map<String, Object> updateFamilyContact(Integer id, Map<String, Object> body) {
        int affected = jdbc.update("UPDATE family_customer SET relation = COALESCE(?, relation), authorized_pickup = ?, is_emergency_contact = ?, priority = COALESCE(?, priority) WHERE id = ?",
                text(body.get("relation")), isTrue(body.get("authorizedPickup")) ? 1 : 0, isTrue(body.get("isEmergencyContact")) ? 1 : 0,
                body.get("priority") == null ? null : toInt(body.get("priority")), id);
        if (affected == 0) throw new BusinessException(404, "家属绑定关系不存在");
        return familyContacts(null).stream().filter(c -> Integer.valueOf(id).equals(c.get("id"))).findFirst().orElse(null);
    }

    /** 解除家属/老人与客户的绑定关系（立即失去该老人数据的访问权限） */
    public void deleteFamilyContact(Integer id) {
        int affected = jdbc.update("DELETE FROM family_customer WHERE id = ?", id);
        if (affected == 0) throw new BusinessException(404, "家属绑定关系不存在");
    }

    public List<Map<String, Object>> consents(String customerName, String status) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT cf.id, cf.customer_id AS customerId, c.customer_name AS customerName, cf.consent_type AS consentType, cf.title, cf.content, " +
                        "cf.signed_by AS signedBy, cf.relation, cf.sign_time AS signTime, cf.status, cf.remark, cf.create_time AS createTime, cf.file_url AS fileUrl " +
                        "FROM consent_form cf JOIN customer c ON c.id = cf.customer_id WHERE c.is_deleted = 0 ");
        if (StringUtils.hasText(customerName)) { sql.append(" AND c.customer_name LIKE ? "); args.add("%" + customerName.trim() + "%"); }
        if (StringUtils.hasText(status)) { sql.append(" AND cf.status = ? "); args.add(status.trim()); }
        sql.append(" ORDER BY cf.id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> saveConsent(Map<String, Object> body) {
        Integer id = toInt(body.get("id"));
        Integer customerId = toInt(body.get("customerId"));
        String type = text(body.get("consentType"));
        String title = text(body.get("title"));
        if (customerId == null || !StringUtils.hasText(type) || !StringUtils.hasText(title)) throw new BusinessException(400, "请填写客户、知情同意类型和标题");
        String status = StringUtils.hasText(text(body.get("status"))) ? text(body.get("status")) : "待签署";
        String signedBy = text(body.get("signedBy"));
        String fileUrl = text(body.get("fileUrl"));
        if ("已签署".equals(status)) {
            if (!StringUtils.hasText(signedBy)) throw new BusinessException(400, "签署人不能为空");
            // 已签署必须有已上传的签署文件（先调用 POST /api/ops/files 上传附件取得 url）
            if (!StringUtils.hasText(fileUrl)) throw new BusinessException(400, "已签署的知情同意书必须上传签署文件，请先上传附件");
            if (!fileUrl.startsWith("/uploads/")) throw new BusinessException(400, "签署文件地址不合法，请通过附件上传接口获取");
        }
        if (id != null) {
            jdbc.update("UPDATE consent_form SET customer_id=?, consent_type=?, title=?, content=?, signed_by=?, relation=?, sign_time=?, status=?, remark=?, file_url=? WHERE id=?",
                    customerId, type, title, text(body.get("content")), signedBy, text(body.get("relation")), parseDateTime(body.get("signTime")), status, text(body.get("remark")), fileUrl, id);
        } else {
            String consentCols = "customer_id, consent_type, title, content, signed_by, relation, sign_time, status, remark, create_by, file_url";
            String consentMarks = String.join(",", java.util.Collections.nCopies(11, "?"));
            jdbc.update("INSERT INTO consent_form(" + consentCols + ") VALUES(" + consentMarks + ")",
                    customerId, type, title, text(body.get("content")), signedBy, text(body.get("relation")),
                    "已签署".equals(status) && body.get("signTime") == null ? LocalDate.now().atTime(0, 0) : parseDateTime(body.get("signTime")),
                    status, text(body.get("remark")), UserContext.require().getId(), fileUrl);
            id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        }
        final int savedId = id;
        return consents(null, null).stream().filter(c -> Integer.valueOf(savedId).equals(c.get("id"))).findFirst().orElse(null);
    }

    public List<Map<String, Object>> visitRestrictions(Integer customerId) {
        jdbc.update("UPDATE visit_restriction SET status = '已失效' WHERE status = '生效中' AND end_date IS NOT NULL AND end_date < CURDATE()");
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT vr.id, vr.customer_id AS customerId, c.customer_name AS customerName, vr.restriction_type AS restrictionType, vr.reason, " +
                        "vr.start_date AS startDate, vr.end_date AS endDate, vr.status, vr.create_time AS createTime FROM visit_restriction vr " +
                        "JOIN customer c ON c.id = vr.customer_id WHERE c.is_deleted = 0 ");
        if (customerId != null) { sql.append(" AND vr.customer_id = ? "); args.add(customerId); }
        sql.append(" ORDER BY vr.id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> saveVisitRestriction(Map<String, Object> body) {
        Integer customerId = toInt(body.get("customerId"));
        LocalDate start = parseDate(body.get("startDate"));
        if (customerId == null) throw new BusinessException(400, "请选择客户");
        if (start == null) start = LocalDate.now();
        jdbc.update("INSERT INTO visit_restriction(customer_id, restriction_type, reason, start_date, end_date, status, create_by) VALUES(?,?,?,?,?, '生效中', ?)",
                customerId, StringUtils.hasText(text(body.get("restrictionType"))) ? text(body.get("restrictionType")) : "探视限制", text(body.get("reason")), start, parseDate(body.get("endDate")), UserContext.require().getId());
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        return visitRestrictions(null).stream().filter(r -> Integer.valueOf(id).equals(r.get("id"))).findFirst().orElse(null);
    }

    public Map<String, Object> releaseVisitRestriction(Integer id) {
        int affected = jdbc.update("UPDATE visit_restriction SET status = '已解除' WHERE id = ? AND status = '生效中'", id);
        if (affected == 0) throw new BusinessException(400, "探视限制不存在或已解除");
        return visitRestrictions(null).stream().filter(r -> Integer.valueOf(id).equals(r.get("id"))).findFirst().orElse(null);
    }

    public List<Map<String, Object>> notifications(Integer customerId) {
        if (customerId != null) {
            return RowUtil.normalize(jdbc.queryForList(
                    "SELECT id, customer_id AS customerId, notify_type AS notifyType, title, content, is_read AS isRead, create_time AS createTime FROM notification_record WHERE customer_id = ? ORDER BY id DESC LIMIT 100", customerId));
        }
        return RowUtil.normalize(jdbc.queryForList(
                "SELECT nr.id, nr.customer_id AS customerId, c.customer_name AS customerName, nr.notify_type AS notifyType, nr.title, nr.content, nr.is_read AS isRead, nr.create_time AS createTime FROM notification_record nr LEFT JOIN customer c ON c.id = nr.customer_id ORDER BY nr.id DESC LIMIT 100"));
    }

    // ===================== 工单回访 =====================
    public List<Map<String, Object>> tickets(String status, String customerName) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT t.id, t.customer_id AS customerId, c.customer_name AS customerName, t.type, t.title, t.content, t.priority, t.status, t.source, t.handler, " +
                        "t.handle_result AS handleResult, t.create_time AS createTime, t.handle_time AS handleTime, t.satisfaction, t.follow_up_result AS followUpResult, " +
                        "t.follow_up_by AS followUpBy, t.follow_up_time AS followUpTime FROM service_ticket t LEFT JOIN customer c ON c.id = t.customer_id WHERE 1=1 ");
        if (StringUtils.hasText(status)) { sql.append(" AND t.status = ? "); args.add(status.trim()); }
        if (StringUtils.hasText(customerName)) { sql.append(" AND c.customer_name LIKE ? "); args.add("%" + customerName.trim() + "%"); }
        sql.append(" ORDER BY t.id DESC LIMIT 200");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> followUpTicket(Integer id, Map<String, Object> body) {
        Integer satisfaction = toInt(body.get("satisfaction"));
        if (satisfaction == null || satisfaction < 1 || satisfaction > 5) throw new BusinessException(400, "满意度评分应为1-5");
        List<Map<String, Object>> tRows = jdbc.queryForList("SELECT status, follow_up_time FROM service_ticket WHERE id = ?", id);
        if (tRows.isEmpty()) throw new BusinessException(404, "服务工单不存在");
        if (tRows.get(0).get("follow_up_time") != null) throw new BusinessException(400, "该工单已完成回访，不能重复录入满意度");
        if (!List.of("已完成", "已关闭").contains(String.valueOf(tRows.get(0).get("status")))) throw new BusinessException(400, "只有已完成/已关闭的工单可以回访");
        int affected = jdbc.update("UPDATE service_ticket SET satisfaction = ?, follow_up_result = ?, follow_up_by = ?, follow_up_time = NOW() WHERE id = ?",
                satisfaction, text(body.get("followUpResult")), UserContext.require().getNickname(), id);
        if (affected == 0) throw new BusinessException(404, "服务工单不存在");
        return tickets(null, null).stream().filter(t -> Integer.valueOf(id).equals(t.get("id"))).findFirst().orElse(null);
    }

    // ===================== helpers =====================
    private boolean isTrue(Object v) { return "1".equals(String.valueOf(v)) || "true".equalsIgnoreCase(String.valueOf(v)) || Boolean.TRUE.equals(v); }
    private String text(Object v) { return v == null ? null : String.valueOf(v).trim(); }
    private BigDecimal decimal(Object v) { if (v == null || String.valueOf(v).isBlank()) return BigDecimal.ZERO; try { return new BigDecimal(String.valueOf(v).trim()); } catch (Exception e) { throw new BusinessException(400, "金额格式不正确"); } }
    private int safeInt(Object v) { if (v == null || String.valueOf(v).isBlank()) return 0; try { return Integer.parseInt(String.valueOf(v).trim()); } catch (Exception e) { return 0; } }
    private Integer toInt(Object v) { if (v == null || String.valueOf(v).isBlank()) return null; if (v instanceof Number n) return n.intValue(); try { return Integer.parseInt(String.valueOf(v).trim()); } catch (NumberFormatException e) { throw new BusinessException(400, "参数格式不正确"); } }
    private LocalDate parseDate(Object v) { if (v == null || String.valueOf(v).isBlank()) return null; try { return LocalDate.parse(String.valueOf(v).trim().substring(0, 10)); } catch (Exception e) { throw new BusinessException(400, "日期格式不正确"); } }
    private java.time.LocalDateTime parseDateTime(Object v) { if (v == null || String.valueOf(v).isBlank()) return null; try { return java.time.LocalDateTime.parse(normalizeDateTime(String.valueOf(v).trim()).replace(' ', 'T')); } catch (Exception e) { throw new BusinessException(400, "时间格式不正确"); } }
    private String normalizeDateTime(String v) { if (v == null) return null; String s = v.trim().replace('T', ' '); if (s.length() == 16) s += ":00"; return s; }
}
