package com.neusoft.elderlycare.service;

import com.neusoft.elderlycare.common.BusinessException;
import com.neusoft.elderlycare.common.RowUtil;
import com.neusoft.elderlycare.util.UserContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 药房/用药管理员：药品库存、用药计划、发药执行与预警（角色 10）
 */
@Service
public class PharmacistService {

    private final JdbcTemplate jdbc;

    public PharmacistService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Map<String, Object>> medicines(String name) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT id, name, spec, unit, stock, min_stock AS minStock, expiry_date AS expiryDate, is_special AS isSpecial, " +
                        "manufacturer, remark, CASE WHEN stock <= min_stock THEN 1 ELSE 0 END AS lowStock, " +
                        "CASE WHEN expiry_date IS NOT NULL AND expiry_date < CURDATE() THEN 1 ELSE 0 END AS expired, " +
                        "CASE WHEN expiry_date IS NOT NULL AND expiry_date BETWEEN CURDATE() AND DATE_ADD(CURDATE(), INTERVAL 30 DAY) THEN 1 ELSE 0 END AS expiringSoon " +
                        "FROM medicine WHERE is_deleted = 0 ");
        if (StringUtils.hasText(name)) {
            sql.append(" AND name LIKE ? ");
            args.add("%" + name.trim() + "%");
        }
        sql.append(" ORDER BY id");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> saveMedicine(Map<String, Object> body) {
        Integer id = toInt(body.get("id"));
        String name = text(body.get("name"));
        if (!StringUtils.hasText(name)) {
            throw new BusinessException(400, "药品名称不能为空");
        }
        int stock = safeInt(body.get("stock"));
        int minStock = body.get("minStock") == null || String.valueOf(body.get("minStock")).isBlank() ? 10 : safeInt(body.get("minStock"));
        if (stock < 0 || minStock < 0) {
            throw new BusinessException(400, "库存数量和预警库存不能为负数");
        }
        LocalDate expiry = parseDate(body.get("expiryDate"));
        int isSpecial = "1".equals(String.valueOf(body.get("isSpecial"))) || Boolean.TRUE.equals(body.get("isSpecial")) ? 1 : 0;
        String spec = text(body.get("spec"));
        String unit = text(body.get("unit"));
        String manufacturer = text(body.get("manufacturer"));
        String remark = text(body.get("remark"));
        if (id != null) {
            // 库存只能通过批次入库/发药/报损流水变动，药品档案编辑不再直接改库存
            int affected = jdbc.update("UPDATE medicine SET name=?, spec=?, unit=?, min_stock=?, expiry_date=?, is_special=?, manufacturer=?, remark=? WHERE id=? AND is_deleted=0",
                    name, spec, unit, minStock, expiry, isSpecial, manufacturer, remark, id);
            if (affected == 0) throw new BusinessException(404, "药品不存在");
        } else {
            jdbc.update("INSERT INTO medicine(name, spec, unit, stock, min_stock, expiry_date, is_special, manufacturer, remark) VALUES(?,?,?,0,?,?,?,?,?)",
                    name, spec, unit, minStock, expiry, isSpecial, manufacturer, remark);
            id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
            if (stock > 0) {
                LocalDate batchExpiry = expiry == null ? LocalDate.now().plusDays(365) : expiry;
                jdbc.update("INSERT INTO medicine_batch(medicine_id, batch_no, expiry_date, qty_on_hand) VALUES(?, 'INIT', ?, ?)", id, batchExpiry, stock);
                Long batchId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
                jdbc.update("INSERT INTO medicine_stock_txn(batch_id, medicine_id, txn_type, quantity, ref_type, remark) VALUES(?, ?, 'IN', ?, 'INIT', '新建药品初始批次')", batchId, id, stock);
                jdbc.update("UPDATE medicine SET stock = ? WHERE id = ?", stock, id);
            }
        }
        final int savedId = id;
        return medicines(null).stream().filter(m -> Integer.valueOf(savedId).equals(m.get("id"))).findFirst().orElse(null);
    }

    public void deleteMedicine(Integer id) {
        Integer activeOrders = jdbc.queryForObject("SELECT COUNT(*) FROM medical_order WHERE medicine_id = ? AND status = 'ACTIVE' AND review_status = 'APPROVED'", Integer.class, id);
        if (activeOrders != null && activeOrders > 0) throw new BusinessException(400, "该药品仍有执行中的医嘱，不能删除/停用");
        Integer stock = jdbc.queryForObject("SELECT COALESCE(SUM(qty_on_hand), 0) FROM medicine_batch WHERE medicine_id = ?", Integer.class, id);
        if (stock != null && stock > 0) throw new BusinessException(400, "该药品仍有库存，请先报损/退库后再删除");
        int affected = jdbc.update("UPDATE medicine SET is_deleted = 1 WHERE id = ?", id);
        if (affected == 0) throw new BusinessException(404, "药品不存在");
    }

    public List<Map<String, Object>> customers() {
        return RowUtil.normalize(jdbc.queryForList(
                "SELECT c.id, c.customer_name AS customerName, c.room_no AS roomNo, b.bed_no AS bedNo, c.attention AS allergyNote, c.psychosomatic_state AS healthNote, s.id AS stayId " +
                        "FROM customer c JOIN stay s ON s.customer_id = c.id AND s.status IN ('IN_RESIDENCE','OUT','HOSPITAL') LEFT JOIN bed b ON b.id = s.current_bed_id WHERE c.is_deleted = 0 ORDER BY c.id"));
    }

    public List<Map<String, Object>> plans(String customerName, String status) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT p.id, p.customer_id AS customerId, c.customer_name AS customerName, c.room_no AS roomNo, b.bed_no AS bedNo, " +
                        "p.medicine_id AS medicineId, m.name AS medicineName, m.spec, m.unit, m.is_special AS isSpecial, m.stock, " +
                        "p.dosage, p.frequency, p.start_date AS startDate, p.end_date AS endDate, p.doctor_name AS doctorName, " +
                        "p.status, p.remark, p.create_time AS createTime FROM medication_plan p JOIN customer c ON c.id = p.customer_id " +
                        "JOIN medicine m ON m.id = p.medicine_id LEFT JOIN bed b ON b.id = c.bed_id WHERE c.is_deleted = 0 AND m.is_deleted = 0 ");
        if (StringUtils.hasText(customerName)) {
            sql.append(" AND c.customer_name LIKE ? ");
            args.add("%" + customerName.trim() + "%");
        }
        if (StringUtils.hasText(status)) {
            sql.append(" AND p.status = ? ");
            args.add(status.trim());
        }
        sql.append(" ORDER BY p.id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> savePlan(Integer userId, Map<String, Object> body) {
        Integer id = toInt(body.get("id"));
        Integer customerId = toInt(body.get("customerId"));
        Integer medicineId = toInt(body.get("medicineId"));
        if (id == null) {
            if (customerId == null) throw new BusinessException(400, "请选择用药客户");
            if (medicineId == null) throw new BusinessException(400, "请选择药品");
            Integer cCount = jdbc.queryForObject("SELECT COUNT(*) FROM customer WHERE id = ? AND is_deleted = 0", Integer.class, customerId);
            if (cCount == null || cCount == 0) throw new BusinessException(404, "客户不存在");
            Integer mCount = jdbc.queryForObject("SELECT COUNT(*) FROM medicine WHERE id = ? AND is_deleted = 0", Integer.class, medicineId);
            if (mCount == null || mCount == 0) throw new BusinessException(404, "药品不存在");
        }
        String dosage = text(body.get("dosage"));
        String frequency = text(body.get("frequency"));
        if (!StringUtils.hasText(dosage) || !StringUtils.hasText(frequency)) {
            throw new BusinessException(400, "用法用量和给药频次不能为空");
        }
        LocalDate start = parseDate(body.get("startDate"));
        if (start == null) start = LocalDate.now();
        LocalDate end = parseDate(body.get("endDate"));
        if (end != null && end.isBefore(start)) {
            throw new BusinessException(400, "结束日期不能早于开始日期");
        }
        String doctor = text(body.get("doctorName"));
        String remark = text(body.get("remark"));
        if (id != null) {
            int affected = jdbc.update("UPDATE medication_plan SET customer_id=?, medicine_id=?, dosage=?, frequency=?, start_date=?, end_date=?, doctor_name=?, remark=? WHERE id=?",
                    customerId, medicineId, dosage, frequency, start, end, doctor, remark, id);
            if (affected == 0) throw new BusinessException(404, "用药计划不存在");
        } else {
            jdbc.update("INSERT INTO medication_plan(customer_id, medicine_id, dosage, frequency, start_date, end_date, doctor_name, status, remark, create_by) VALUES(?,?,?,?,?,?,?, '执行中', ?, ?)",
                    customerId, medicineId, dosage, frequency, start, end, doctor, remark, userId);
            id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        }
        final int savedId = id;
        return plans(null, null).stream().filter(p -> Integer.valueOf(savedId).equals(p.get("id"))).findFirst().orElse(null);
    }

    public Map<String, Object> stopPlan(Integer id) {
        int affected = jdbc.update("UPDATE medication_plan SET status = '已停用' WHERE id = ?", id);
        if (affected == 0) throw new BusinessException(404, "用药计划不存在");
        return plans(null, null).stream().filter(p -> Integer.valueOf(id).equals(p.get("id"))).findFirst().orElse(null);
    }

    public List<Map<String, Object>> records(String customerName) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT r.id, r.plan_id AS planId, r.customer_id AS customerId, c.customer_name AS customerName, r.medicine_id AS medicineId, " +
                        "m.name AS medicineName, r.quantity, r.administer_time AS administerTime, r.administer_name AS administerName, r.checker_name AS checkerName, " +
                        "r.status, r.remark, r.create_time AS createTime FROM medication_record r JOIN customer c ON c.id = r.customer_id " +
                        "JOIN medicine m ON m.id = r.medicine_id WHERE 1=1 ");
        if (StringUtils.hasText(customerName)) {
            sql.append(" AND c.customer_name LIKE ? ");
            args.add("%" + customerName.trim() + "%");
        }
        sql.append(" ORDER BY r.id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    @Transactional
    public Map<String, Object> dispense(Integer userId, Map<String, Object> body) {
        Integer planId = toInt(body.get("planId"));
        if (planId == null) throw new BusinessException(400, "请选择用药计划");
        List<Map<String, Object>> planRows = jdbc.queryForList("SELECT * FROM medication_plan WHERE id = ?", planId);
        if (planRows.isEmpty()) throw new BusinessException(404, "用药计划不存在");
        Map<String, Object> plan = planRows.get(0);
        if (!"执行中".equals(String.valueOf(plan.get("status")))) {
            throw new BusinessException(400, "该用药计划已停用，不能执行");
        }
        int quantity = safeInt(body.get("quantity"));
        if (quantity <= 0) throw new BusinessException(400, "发药数量必须大于0");
        Integer medicineId = ((Number) plan.get("medicine_id")).intValue();
        Integer customerId = ((Number) plan.get("customer_id")).intValue();
        Map<String, Object> medicine = jdbc.queryForMap("SELECT * FROM medicine WHERE id = ? AND is_deleted = 0", medicineId);
        int stock = ((Number) medicine.get("stock")).intValue();
        if (stock < quantity) throw new BusinessException(400, "药品库存不足，当前库存 " + stock);
        LocalDate today = LocalDate.now();
        LocalDate pStart = parseDate(plan.get("start_date"));
        LocalDate pEnd = parseDate(plan.get("end_date"));
        if (pStart != null && today.isBefore(pStart)) throw new BusinessException(400, "用药计划尚未开始，不能发药");
        if (pEnd != null && today.isAfter(pEnd)) throw new BusinessException(400, "用药计划已结束，请停用或续开医嘱");
        LocalDate medExpiry = parseDate(medicine.get("expiry_date"));
        if (medExpiry != null && medExpiry.isBefore(today)) throw new BusinessException(400, "该药品已过期（效期 " + medExpiry + "），禁止发药");
        UserContext.LoginUser user = UserContext.require();
        String checker = text(body.get("checkerName"));
        Integer checkerId = body.get("checkerId") == null ? null : Integer.valueOf(String.valueOf(body.get("checkerId")));
        if (checkerId != null) {
            if (checkerId.equals(user.getId())) throw new BusinessException(400, "复核人不能是发药人本人");
            List<String> names = jdbc.queryForList("SELECT nickname FROM `user` WHERE id = ? AND is_deleted = 0", String.class, checkerId);
            if (names.isEmpty()) throw new BusinessException(400, "复核人账号不存在或已停用");
            checker = names.get(0);
        } else if (StringUtils.hasText(checker)) {
            List<Integer> ids = jdbc.queryForList("SELECT id FROM `user` WHERE nickname = ? AND is_deleted = 0", Integer.class, checker);
            if (ids.isEmpty() || ids.contains(user.getId())) throw new BusinessException(400, "复核人必须为另一名真实在岗人员（请传复核人账号 checkerId）");
        }
        if (Integer.valueOf(1).equals(((Number) medicine.get("is_special")).intValue()) && !StringUtils.hasText(checker)) {
            throw new BusinessException(400, "特殊管理药品需双人复核，请选择复核人账号");
        }
        String administerTime = text(body.get("administerTime"));
        if (StringUtils.hasText(administerTime)) {
            jdbc.update("INSERT INTO medication_record(plan_id, customer_id, medicine_id, quantity, administer_time, administer_by, administer_name, checker_name, status, remark) VALUES(?,?,?,?,?,?,?,?, '已执行', ?)",
                    planId, customerId, medicineId, quantity, administerTime.replace('T', ' '), user.getId(), user.getNickname(), checker, text(body.get("remark")));
        } else {
            jdbc.update("INSERT INTO medication_record(plan_id, customer_id, medicine_id, quantity, administer_time, administer_by, administer_name, checker_name, status, remark) VALUES(?,?,?,?,NOW(),?,?,?, '已执行', ?)",
                    planId, customerId, medicineId, quantity, user.getId(), user.getNickname(), checker, text(body.get("remark")));
        }
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        int stockAffected = jdbc.update("UPDATE medicine SET stock = stock - ? WHERE id = ? AND stock >= ?", quantity, medicineId, quantity);
        if (stockAffected == 0) throw new BusinessException(409, "药品库存不足或已变化，请刷新后重试");
        // 兼容旧发药入口：同步按 FEFO 扣减未过期批次并记录库存流水，保持批次合计 = medicine.stock
        int remain = quantity;
        for (Map<String, Object> batch : jdbc.queryForList("SELECT * FROM medicine_batch WHERE medicine_id = ? AND qty_on_hand > 0 AND expiry_date >= CURDATE() ORDER BY expiry_date, id FOR UPDATE", medicineId)) {
            if (remain <= 0) break;
            int have = ((Number) batch.get("qty_on_hand")).intValue();
            int take = Math.min(remain, have);
            jdbc.update("UPDATE medicine_batch SET qty_on_hand = qty_on_hand - ? WHERE id = ?", take, batch.get("id"));
            jdbc.update("INSERT INTO medicine_stock_txn(batch_id, medicine_id, txn_type, quantity, ref_type, operator_id, operator_name, remark) VALUES(?, ?, 'OUT', ?, 'LEGACY_DISPENSE', ?, ?, '旧发药入口扣减')",
                    batch.get("id"), medicineId, -take, user.getId(), user.getNickname());
            remain -= take;
        }
        if (remain > 0) throw new BusinessException(400, "可用未过期批次库存不足（缺口 " + remain + "），禁止发药");
        jdbc.update("UPDATE medicine SET stock = (SELECT COALESCE(SUM(qty_on_hand), 0) FROM medicine_batch WHERE medicine_id = ?) WHERE id = ?", medicineId, medicineId);
        return records(null).stream().filter(r -> Integer.valueOf(id).equals(r.get("id"))).findFirst().orElse(null);
    }

    private boolean isOne(Object v) {
        return v instanceof Number n && n.intValue() == 1;
    }

    public Map<String, Object> alerts() {
        List<Map<String, Object>> all = medicines(null);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("lowStock", all.stream().filter(m -> isOne(m.get("lowStock"))).toList());
        result.put("expiringSoon", all.stream().filter(m -> isOne(m.get("expiringSoon"))).toList());
        result.put("expired", all.stream().filter(m -> isOne(m.get("expired"))).toList());
        result.put("special", all.stream().filter(m -> isOne(m.get("isSpecial"))).toList());
        return result;
    }

    private LocalDate parseDate(Object v) {
        if (v == null || String.valueOf(v).isBlank()) return null;
        try { return LocalDate.parse(String.valueOf(v).trim().substring(0, 10)); } catch (Exception e) { throw new BusinessException(400, "日期格式不正确"); }
    }

    private int safeInt(Object v) {
        if (v == null || String.valueOf(v).isBlank()) return 0;
        try { return Integer.parseInt(String.valueOf(v).trim()); } catch (Exception e) { throw new BusinessException(400, "数字格式不正确"); }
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
