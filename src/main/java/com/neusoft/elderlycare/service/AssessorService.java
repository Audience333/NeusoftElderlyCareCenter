package com.neusoft.elderlycare.service;

import com.neusoft.elderlycare.common.BusinessException;
import com.neusoft.elderlycare.common.RowUtil;
import com.neusoft.elderlycare.util.UserContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 入住评估师/销售顾问：意向客户跟进、入住评估、床位空缺与合同到期提醒（角色 9）
 */
@Service
public class AssessorService {

    private final JdbcTemplate jdbc;
    private final BedStateService bedStateService;

    public AssessorService(JdbcTemplate jdbc, BedStateService bedStateService) {
        this.jdbc = jdbc;
        this.bedStateService = bedStateService;
    }

    public List<Map<String, Object>> listLeads(String name, String status) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT id, name, phone, age, sex, source, intention_level AS intentionLevel, status, next_follow_time AS nextFollowTime, " +
                        "remark, create_time AS createTime, update_time AS updateTime FROM customer_lead WHERE is_deleted = 0 ");
        if (StringUtils.hasText(name)) {
            sql.append(" AND name LIKE ? ");
            args.add("%" + name.trim() + "%");
        }
        if (StringUtils.hasText(status)) {
            sql.append(" AND status = ? ");
            args.add(status.trim());
        }
        sql.append(" ORDER BY id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> saveLead(Integer userId, Map<String, Object> body) {
        Integer id = toInt(body.get("id"));
        String name = text(body.get("name"));
        if (!StringUtils.hasText(name)) {
            throw new BusinessException(400, "意向客户姓名不能为空");
        }
        String phone = text(body.get("phone"));
        Integer age = toInt(body.get("age"));
        Integer sex = toInt(body.get("sex"));
        String source = text(body.get("source"));
        String intention = StringUtils.hasText(text(body.get("intentionLevel"))) ? text(body.get("intentionLevel")) : "中";
        String status = StringUtils.hasText(text(body.get("status"))) ? text(body.get("status")) : "新线索";
        LocalDate nextFollow = parseDate(body.get("nextFollowTime"));
        String remark = text(body.get("remark"));
        if (id != null) {
            int affected = jdbc.update("UPDATE customer_lead SET name=?, phone=?, age=?, sex=?, source=?, intention_level=?, status=?, next_follow_time=?, remark=?, update_time=NOW() WHERE id=? AND is_deleted=0",
                    name, phone, age, sex, source, intention, status, nextFollow, remark, id);
            if (affected == 0) throw new BusinessException(404, "意向客户不存在");
        } else {
            jdbc.update("INSERT INTO customer_lead(name, phone, age, sex, source, intention_level, status, next_follow_time, remark, create_by) VALUES(?,?,?,?,?,?,?,?,?,?)",
                    name, phone, age, sex, source, intention, status, nextFollow, remark, userId);
            id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        }
        final int savedId = id;
        return listLeads(null, null).stream().filter(l -> Integer.valueOf(savedId).equals(l.get("id"))).findFirst().orElse(null);
    }

    public void deleteLead(Integer id) {
        int affected = jdbc.update("UPDATE customer_lead SET is_deleted = 1 WHERE id = ?", id);
        if (affected == 0) throw new BusinessException(404, "意向客户不存在");
    }

    public List<Map<String, Object>> listAssessments(String elderName) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT a.id, a.lead_id AS leadId, l.name AS leadName, a.customer_id AS customerId, a.elder_name AS elderName, a.age, " +
                        "a.assess_date AS assessDate, a.selfcare_score AS selfcareScore, a.cognition_score AS cognitionScore, " +
                        "a.mobility_score AS mobilityScore, a.risk_score AS riskScore, a.result_level_id AS resultLevelId, " +
                        "a.result_level_name AS resultLevelName, a.suggestion, a.assessor_name AS assessorName, a.create_time AS createTime " +
                        "FROM admission_assessment a LEFT JOIN customer_lead l ON l.id = a.lead_id WHERE (a.is_deleted IS NULL OR a.is_deleted = 0) ");
        if (StringUtils.hasText(elderName)) {
            sql.append(" AND a.elder_name LIKE ? ");
            args.add("%" + elderName.trim() + "%");
        }
        sql.append(" ORDER BY a.id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> saveAssessment(Map<String, Object> body) {
        Integer id = toInt(body.get("id"));
        Integer leadId = toInt(body.get("leadId"));
        Integer customerId = toInt(body.get("customerId"));
        String elderName = text(body.get("elderName"));
        if (leadId != null && !StringUtils.hasText(elderName)) {
            List<Map<String, Object>> leads = jdbc.queryForList("SELECT name, age FROM customer_lead WHERE id = ? AND is_deleted = 0", leadId);
            if (leads.isEmpty()) throw new BusinessException(404, "意向客户不存在");
            elderName = String.valueOf(leads.get(0).get("name"));
        }
        if (!StringUtils.hasText(elderName)) {
            throw new BusinessException(400, "老人姓名不能为空");
        }
        LocalDate assessDate = parseDate(body.get("assessDate"));
        if (assessDate == null) assessDate = LocalDate.now();
        Integer age = toInt(body.get("age"));
        int selfcare = safeInt(body.get("selfcareScore"));
        int cognition = safeInt(body.get("cognitionScore"));
        int mobility = safeInt(body.get("mobilityScore"));
        int risk = safeInt(body.get("riskScore"));
        Integer levelId = toInt(body.get("resultLevelId"));
        String levelName = null;
        if (levelId != null) {
            List<String> names = jdbc.queryForList("SELECT level_name FROM nurselevel WHERE id = ?", String.class, levelId);
            if (names.isEmpty()) throw new BusinessException(404, "推荐护理级别不存在");
            levelName = names.get(0);
        }
        String suggestion = text(body.get("suggestion"));
        UserContext.LoginUser user = UserContext.require();
        if (id != null) {
            int affected = jdbc.update("UPDATE admission_assessment SET lead_id=?, customer_id=?, elder_name=?, age=?, assess_date=?, selfcare_score=?, cognition_score=?, mobility_score=?, risk_score=?, result_level_id=?, result_level_name=?, suggestion=?, assessor_id=?, assessor_name=? WHERE id=?",
                    leadId, customerId, elderName, age, assessDate, selfcare, cognition, mobility, risk, levelId, levelName, suggestion, user.getId(), user.getNickname(), id);
            if (affected == 0) throw new BusinessException(404, "评估记录不存在");
        } else {
            jdbc.update("INSERT INTO admission_assessment(lead_id, customer_id, elder_name, age, assess_date, selfcare_score, cognition_score, mobility_score, risk_score, result_level_id, result_level_name, suggestion, assessor_id, assessor_name) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                    leadId, customerId, elderName, age, assessDate, selfcare, cognition, mobility, risk, levelId, levelName, suggestion, user.getId(), user.getNickname());
            id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
            if (leadId != null) {
                jdbc.update("UPDATE customer_lead SET status = '已评估', update_time = NOW() WHERE id = ? AND status NOT IN ('已入住','已流失')", leadId);
            }
        }
        final int savedId = id;
        return listAssessments(null).stream().filter(a -> Integer.valueOf(savedId).equals(a.get("id"))).findFirst().orElse(null);
    }

    public void deleteAssessment(Integer id) {
        // 评估记录属于健康档案，只做逻辑作废，不物理删除
        int affected = jdbc.update("UPDATE admission_assessment SET is_deleted = 1 WHERE id = ? AND (is_deleted IS NULL OR is_deleted = 0)", id);
        if (affected == 0) throw new BusinessException(404, "评估记录不存在或已作废");
    }

    public Map<String, Object> reminders() {
        Map<String, Object> result = new LinkedHashMap<>();
        // 空床口径与 BedStateService 完全一致：排除待清洁/消毒、维修、停用、报废、被预约/保留锁定、房间停用的床位
        List<Map<String, Object>> vacantBeds = new ArrayList<>();
        for (Map<String, Object> b : jdbc.queryForList(
                "SELECT b.id AS bedId, b.bed_no AS bedNo, b.room_no AS roomNo, r.room_floor AS roomFloor, r.room_type AS roomType, r.gender_policy AS genderPolicy " +
                        "FROM bed b LEFT JOIN room r ON r.room_no = b.room_no ORDER BY b.room_no, b.bed_no")) {
            if (bedStateService.isAvailable(((Number) b.get("bedId")).intValue())) {
                vacantBeds.add(RowUtil.normalizeOne(b));
            }
        }
        result.put("vacantCount", vacantBeds.size());
        result.put("vacantBeds", vacantBeds);
        result.put("expiringContracts", RowUtil.normalize(jdbc.queryForList(
                "SELECT c.id AS customerId, c.customer_name AS customerName, c.room_no AS roomNo, b.bed_no AS bedNo, c.expiration_date AS expirationDate, " +
                        "DATEDIFF(c.expiration_date, CURDATE()) AS daysLeft, c.contact_tel AS contactTel, c.family_member AS familyMember " +
                        "FROM customer c LEFT JOIN bed b ON b.id = c.bed_id WHERE c.is_deleted = 0 " +
                        "AND EXISTS (SELECT 1 FROM stay s WHERE s.customer_id = c.id AND s.status IN ('IN_RESIDENCE','OUT','HOSPITAL')) " +
                        "AND c.expiration_date BETWEEN CURDATE() AND DATE_ADD(CURDATE(), INTERVAL 60 DAY) ORDER BY c.expiration_date ASC")));
        List<Map<String, Object>> leads = listLeads(null, null);
        long followToday = leads.stream().filter(l -> l.get("nextFollowTime") != null && !"已入住".equals(l.get("status")) && !"已流失".equals(l.get("status")))
                .filter(l -> String.valueOf(l.get("nextFollowTime")).compareTo(LocalDate.now().plusDays(3).toString()) <= 0).count();
        result.put("followDueLeads", followToday);
        return result;
    }

    public List<Map<String, Object>> levelOptions() {
        return RowUtil.normalize(jdbc.queryForList(
                "SELECT id, level_name AS levelName FROM nurselevel WHERE (is_deleted IS NULL OR is_deleted = 0) AND level_status = 1 ORDER BY id"));
    }

    private int safeInt(Object v) {
        if (v == null || String.valueOf(v).isBlank()) return 0;
        try { return Integer.parseInt(String.valueOf(v).trim()); } catch (Exception e) { return 0; }
    }

    private LocalDate parseDate(Object v) {
        if (v == null || String.valueOf(v).isBlank()) return null;
        try { return LocalDate.parse(String.valueOf(v).trim().substring(0, 10)); } catch (Exception e) { throw new BusinessException(400, "日期格式不正确"); }
    }

    private String text(Object v) {
        return v == null ? null : String.valueOf(v).trim();
    }

    private Integer toInt(Object v) {
        if (v == null || String.valueOf(v).isBlank()) return null;
        if (v instanceof Number n) return n.intValue();
        try { return Integer.parseInt(String.valueOf(v).trim()); } catch (NumberFormatException e) { throw new BusinessException(400, "参数格式不正确"); }
    }
}
