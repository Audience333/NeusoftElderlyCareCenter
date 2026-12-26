package com.neusoft.elderlycare.service;

import com.neusoft.elderlycare.common.BusinessException;
import com.neusoft.elderlycare.common.RowUtil;
import com.neusoft.elderlycare.util.UserContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 运营优化：设备借还、个人物品/自带药、应急预案/演练/物资/事件、离线补录、备份恢复演练
 */
@Service
public class OpsSupportService {

    private final JdbcTemplate jdbc;

    public OpsSupportService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ===================== 设备借还 =====================
    public List<Map<String, Object>> devices(String name) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder("SELECT id, name, asset_type AS assetType, asset_code AS assetCode, status, location, remark, create_time AS createTime FROM device_asset WHERE is_deleted = 0 ");
        if (StringUtils.hasText(name)) { sql.append(" AND name LIKE ? "); args.add("%" + name.trim() + "%"); }
        sql.append(" ORDER BY id");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> saveDevice(Map<String, Object> body) {
        Integer id = toInt(body.get("id"));
        String name = text(body.get("name"));
        if (!StringUtils.hasText(name)) throw new BusinessException(400, "设备名称不能为空");
        String status = StringUtils.hasText(text(body.get("status"))) ? text(body.get("status")) : "在库";
        if (id != null) {
            jdbc.update("UPDATE device_asset SET name=?, asset_type=?, asset_code=?, status=?, location=?, remark=? WHERE id=? AND is_deleted=0",
                    name, text(body.get("assetType")), text(body.get("assetCode")), status, text(body.get("location")), text(body.get("remark")), id);
        } else {
            jdbc.update("INSERT INTO device_asset(name, asset_type, asset_code, status, location, remark) VALUES(?,?,?,?,?,?)",
                    name, text(body.get("assetType")), text(body.get("assetCode")), status, text(body.get("location")), text(body.get("remark")));
            id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        }
        final int savedId = id;
        return devices(null).stream().filter(d -> Integer.valueOf(savedId).equals(d.get("id"))).findFirst().orElse(null);
    }

    public List<Map<String, Object>> loans(String status) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT l.id, l.device_id AS deviceId, d.name AS deviceName, d.asset_code AS assetCode, l.customer_id AS customerId, c.customer_name AS customerName, " +
                        "c.room_no AS roomNo, l.borrower_name AS borrowerName, l.loan_time AS loanTime, l.expected_return_time AS expectedReturnTime, " +
                        "l.actual_return_time AS actualReturnTime, l.status, l.remark, CASE WHEN l.status = '借出' AND l.expected_return_time < NOW() THEN 1 ELSE 0 END AS overdue " +
                        "FROM device_loan l JOIN device_asset d ON d.id = l.device_id LEFT JOIN customer c ON c.id = l.customer_id WHERE 1=1 ");
        if (StringUtils.hasText(status)) { sql.append(" AND l.status = ? "); args.add(status.trim()); }
        sql.append(" ORDER BY l.id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    @Transactional
    public Map<String, Object> loanDevice(Map<String, Object> body) {
        Integer deviceId = toInt(body.get("deviceId"));
        if (deviceId == null) throw new BusinessException(400, "请选择设备");
        List<Map<String, Object>> devs = jdbc.queryForList("SELECT * FROM device_asset WHERE id = ? AND is_deleted = 0", deviceId);
        if (devs.isEmpty()) throw new BusinessException(404, "设备不存在");
        if (!"在库".equals(String.valueOf(devs.get(0).get("status")))) throw new BusinessException(400, "该设备当前不在库，无法借出");
        Integer customerId = toInt(body.get("customerId"));
        String borrower = text(body.get("borrowerName"));
        if (customerId != null) {
            List<String> names = jdbc.queryForList("SELECT customer_name FROM customer WHERE id = ? AND is_deleted = 0", String.class, customerId);
            if (names.isEmpty()) throw new BusinessException(404, "客户不存在");
            if (!StringUtils.hasText(borrower)) borrower = names.get(0);
        }
        if (!StringUtils.hasText(borrower)) throw new BusinessException(400, "请填写借用人");
        String expected = normalizeDateTime(text(body.get("expectedReturnTime")));
        if (!StringUtils.hasText(expected)) expected = LocalDateTime.now().plusDays(7).withSecond(0).withNano(0).toString().replace('T', ' ');
        jdbc.update("INSERT INTO device_loan(device_id, customer_id, borrower_name, expected_return_time, status, remark, operator_id) VALUES(?,?,?,?, '借出', ?, ?)",
                deviceId, customerId, borrower, expected, text(body.get("remark")), UserContext.require().getId());
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        jdbc.update("UPDATE device_asset SET status = '借出' WHERE id = ?", deviceId);
        return loans(null).stream().filter(l -> Integer.valueOf(id).equals(l.get("id"))).findFirst().orElse(null);
    }

    @Transactional
    public Map<String, Object> returnLoan(Integer id) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM device_loan WHERE id = ?", id);
        if (rows.isEmpty()) throw new BusinessException(404, "借用记录不存在");
        if (!"借出".equals(String.valueOf(rows.get(0).get("status")))) throw new BusinessException(400, "该设备已归还");
        jdbc.update("UPDATE device_loan SET status = '已归还', actual_return_time = NOW() WHERE id = ?", id);
        jdbc.update("UPDATE device_asset SET status = '在库' WHERE id = ?", rows.get(0).get("device_id"));
        return loans(null).stream().filter(l -> Integer.valueOf(id).equals(l.get("id"))).findFirst().orElse(null);
    }

    // ===================== 个人物品 / 自带药 =====================
    public List<Map<String, Object>> belongings(Integer customerId) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder("SELECT pb.id, pb.customer_id AS customerId, c.customer_name AS customerName, c.room_no AS roomNo, pb.item_name AS itemName, pb.quantity, pb.keeper, pb.storage_location AS storageLocation, pb.status, pb.register_time AS registerTime, pb.return_time AS returnTime, pb.remark FROM personal_belonging pb JOIN customer c ON c.id = pb.customer_id WHERE c.is_deleted = 0 ");
        if (customerId != null) { sql.append(" AND pb.customer_id = ? "); args.add(customerId); }
        sql.append(" ORDER BY pb.id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> saveBelonging(Map<String, Object> body) {
        Integer customerId = toInt(body.get("customerId"));
        String item = text(body.get("itemName"));
        if (customerId == null || !StringUtils.hasText(item)) throw new BusinessException(400, "请选择客户并填写物品名称");
        jdbc.update("INSERT INTO personal_belonging(customer_id, item_name, quantity, keeper, storage_location, remark) VALUES(?,?,?,?,?,?)",
                customerId, item, body.get("quantity") == null ? 1 : toInt(body.get("quantity")), text(body.get("keeper")), text(body.get("storageLocation")), text(body.get("remark")));
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        return belongings(null).stream().filter(b -> Integer.valueOf(id).equals(b.get("id"))).findFirst().orElse(null);
    }

    public Map<String, Object> updateBelongingStatus(Integer id, Map<String, Object> body) {
        String status = text(body.get("status"));
        if (!List.of("在管", "已归还", "已处置").contains(status)) throw new BusinessException(400, "不支持的物品状态");
        int affected = jdbc.update("UPDATE personal_belonging SET status = ?, return_time = CASE WHEN ? = '在管' THEN NULL ELSE NOW() END WHERE id = ?", status, status, id);
        if (affected == 0) throw new BusinessException(404, "物品记录不存在");
        return belongings(null).stream().filter(b -> Integer.valueOf(id).equals(b.get("id"))).findFirst().orElse(null);
    }

    public List<Map<String, Object>> personalMedicines(Integer customerId) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder("SELECT pm.id, pm.customer_id AS customerId, c.customer_name AS customerName, c.room_no AS roomNo, pm.medicine_name AS medicineName, pm.spec, pm.quantity, pm.unit, pm.expiry_date AS expiryDate, pm.keeper, pm.status, pm.register_time AS registerTime, pm.remark, CASE WHEN pm.expiry_date IS NOT NULL AND pm.expiry_date < CURDATE() THEN 1 ELSE 0 END AS expired FROM personal_medicine pm JOIN customer c ON c.id = pm.customer_id WHERE c.is_deleted = 0 ");
        if (customerId != null) { sql.append(" AND pm.customer_id = ? "); args.add(customerId); }
        sql.append(" ORDER BY pm.id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> savePersonalMedicine(Map<String, Object> body) {
        Integer customerId = toInt(body.get("customerId"));
        String name = text(body.get("medicineName"));
        if (customerId == null || !StringUtils.hasText(name)) throw new BusinessException(400, "请选择客户并填写药品名称");
        jdbc.update("INSERT INTO personal_medicine(customer_id, medicine_name, spec, quantity, unit, expiry_date, keeper, remark) VALUES(?,?,?,?,?,?,?,?)",
                customerId, name, text(body.get("spec")), body.get("quantity") == null ? 0 : toInt(body.get("quantity")), text(body.get("unit")), parseDate(body.get("expiryDate")), text(body.get("keeper")), text(body.get("remark")));
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        return personalMedicines(null).stream().filter(m -> Integer.valueOf(id).equals(m.get("id"))).findFirst().orElse(null);
    }

    public Map<String, Object> updatePersonalMedicineStatus(Integer id, Map<String, Object> body) {
        String status = text(body.get("status"));
        if (!List.of("在管", "已退回", "已使用", "已销毁").contains(status)) throw new BusinessException(400, "不支持的药品状态");
        int affected = jdbc.update("UPDATE personal_medicine SET status = ? WHERE id = ?", status, id);
        if (affected == 0) throw new BusinessException(404, "自带药记录不存在");
        return personalMedicines(null).stream().filter(m -> Integer.valueOf(id).equals(m.get("id"))).findFirst().orElse(null);
    }

    // ===================== 应急管理 =====================
    public List<Map<String, Object>> emergencyPlans() {
        return RowUtil.normalize(jdbc.queryForList(
                "SELECT id, plan_type AS planType, title, content, steps, contact_tree AS contactTree, status, update_time AS updateTime, create_time AS createTime FROM emergency_plan ORDER BY id"));
    }

    public Map<String, Object> saveEmergencyPlan(Map<String, Object> body) {
        Integer id = toInt(body.get("id"));
        String type = text(body.get("planType"));
        String title = text(body.get("title"));
        if (!StringUtils.hasText(type) || !StringUtils.hasText(title)) throw new BusinessException(400, "请填写预案类型和标题");
        String status = StringUtils.hasText(text(body.get("status"))) ? text(body.get("status")) : "启用";
        if (id != null) {
            jdbc.update("UPDATE emergency_plan SET plan_type=?, title=?, content=?, steps=?, contact_tree=?, status=?, update_time=NOW() WHERE id=?",
                    type, title, text(body.get("content")), text(body.get("steps")), text(body.get("contactTree")), status, id);
        } else {
            jdbc.update("INSERT INTO emergency_plan(plan_type, title, content, steps, contact_tree, status, update_time, create_by) VALUES(?,?,?,?,?,?,NOW(),?)",
                    type, title, text(body.get("content")), text(body.get("steps")), text(body.get("contactTree")), status, UserContext.require().getId());
            id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        }
        final int savedId = id;
        return emergencyPlans().stream().filter(p -> Integer.valueOf(savedId).equals(p.get("id"))).findFirst().orElse(null);
    }

    public List<Map<String, Object>> drills() {
        return RowUtil.normalize(jdbc.queryForList(
                "SELECT d.id, d.plan_id AS planId, p.plan_type AS planType, d.title, d.drill_date AS drillDate, d.participants, d.issues, d.rectification, d.status, d.create_time AS createTime " +
                        "FROM emergency_drill d LEFT JOIN emergency_plan p ON p.id = d.plan_id ORDER BY d.id DESC"));
    }

    public Map<String, Object> saveDrill(Map<String, Object> body) {
        Integer id = toInt(body.get("id"));
        Integer planId = toInt(body.get("planId"));
        String title = text(body.get("title"));
        LocalDate date = parseDate(body.get("drillDate"));
        if (date == null) date = LocalDate.now();
        if (!StringUtils.hasText(title)) throw new BusinessException(400, "请填写演练标题");
        if (id != null) {
            jdbc.update("UPDATE emergency_drill SET plan_id=?, title=?, drill_date=?, participants=?, issues=?, rectification=?, status=? WHERE id=?",
                    planId, title, date, text(body.get("participants")), text(body.get("issues")), text(body.get("rectification")),
                    StringUtils.hasText(text(body.get("status"))) ? text(body.get("status")) : "已完成", id);
        } else {
            jdbc.update("INSERT INTO emergency_drill(plan_id, title, drill_date, participants, issues, rectification, status, create_by) VALUES(?,?,?,?,?,?,?,?)",
                    planId, title, date, text(body.get("participants")), text(body.get("issues")), text(body.get("rectification")),
                    StringUtils.hasText(text(body.get("status"))) ? text(body.get("status")) : "已完成", UserContext.require().getId());
            id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        }
        final int savedId = id;
        return drills().stream().filter(d -> Integer.valueOf(savedId).equals(d.get("id"))).findFirst().orElse(null);
    }

    public List<Map<String, Object>> supplies() {
        return RowUtil.normalize(jdbc.queryForList(
                "SELECT id, name, category, quantity, unit, location, expiry_date AS expiryDate, min_quantity AS minQuantity, status, remark, " +
                        "CASE WHEN quantity < min_quantity THEN 1 ELSE 0 END AS lowStock, " +
                        "CASE WHEN expiry_date IS NOT NULL AND expiry_date < CURDATE() THEN 1 ELSE 0 END AS expired, " +
                        "CASE WHEN expiry_date IS NOT NULL AND expiry_date BETWEEN CURDATE() AND DATE_ADD(CURDATE(), INTERVAL 30 DAY) THEN 1 ELSE 0 END AS expiringSoon " +
                        "FROM emergency_supply ORDER BY id"));
    }

    public Map<String, Object> saveSupply(Map<String, Object> body) {
        Integer id = toInt(body.get("id"));
        String name = text(body.get("name"));
        if (!StringUtils.hasText(name)) throw new BusinessException(400, "物资名称不能为空");
        int qty = body.get("quantity") == null ? 0 : toInt(body.get("quantity"));
        int minQty = body.get("minQuantity") == null ? 0 : toInt(body.get("minQuantity"));
        if (qty < 0 || minQty < 0) throw new BusinessException(400, "数量不能为负数");
        if (id != null) {
            jdbc.update("UPDATE emergency_supply SET name=?, category=?, quantity=?, unit=?, location=?, expiry_date=?, min_quantity=?, status=?, remark=? WHERE id=?",
                    name, text(body.get("category")), qty, text(body.get("unit")), text(body.get("location")), parseDate(body.get("expiryDate")), minQty,
                    StringUtils.hasText(text(body.get("status"))) ? text(body.get("status")) : "正常", text(body.get("remark")), id);
        } else {
            jdbc.update("INSERT INTO emergency_supply(name, category, quantity, unit, location, expiry_date, min_quantity, status, remark) VALUES(?,?,?,?,?,?,?,?,?)",
                    name, text(body.get("category")), qty, text(body.get("unit")), text(body.get("location")), parseDate(body.get("expiryDate")), minQty,
                    StringUtils.hasText(text(body.get("status"))) ? text(body.get("status")) : "正常", text(body.get("remark")));
            id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        }
        final int savedId = id;
        return supplies().stream().filter(s -> Integer.valueOf(savedId).equals(s.get("id"))).findFirst().orElse(null);
    }

    public List<Map<String, Object>> emergencyEvents(String status) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder("SELECT id, event_type AS eventType, title, event_level AS eventLevel, location, description, commander, status, start_time AS startTime, end_time AS endTime, result FROM emergency_event WHERE 1=1 ");
        if (StringUtils.hasText(status)) { sql.append(" AND status = ? "); args.add(status.trim()); }
        sql.append(" ORDER BY id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> saveEmergencyEvent(Map<String, Object> body) {
        String type = text(body.get("eventType"));
        String title = text(body.get("title"));
        if (!StringUtils.hasText(type) || !StringUtils.hasText(title)) throw new BusinessException(400, "请填写事件类型和标题");
        jdbc.update("INSERT INTO emergency_event(event_type, title, event_level, location, description, commander, status, create_by) VALUES(?,?,?,?,?,?, '处置中', ?)",
                type, title, StringUtils.hasText(text(body.get("eventLevel"))) ? text(body.get("eventLevel")) : "一般", text(body.get("location")), text(body.get("description")), text(body.get("commander")), UserContext.require().getId());
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        return emergencyEvents(null).stream().filter(e -> Integer.valueOf(id).equals(e.get("id"))).findFirst().orElse(null);
    }

    public Map<String, Object> closeEmergencyEvent(Integer id, Map<String, Object> body) {
        int affected = jdbc.update("UPDATE emergency_event SET status = '已结束', end_time = NOW(), result = ? WHERE id = ? AND status = '处置中'", text(body.get("result")), id);
        if (affected == 0) throw new BusinessException(400, "应急事件不存在或已结束");
        return emergencyEvents(null).stream().filter(e -> Integer.valueOf(id).equals(e.get("id"))).findFirst().orElse(null);
    }

    // ===================== 离线应急补录 / 备份恢复演练 =====================
    public List<Map<String, Object>> offlineRecords() {
        return RowUtil.normalize(jdbc.queryForList(
                "SELECT id, record_type AS recordType, content, operator_name AS operatorName, status, create_time AS createTime, sync_time AS syncTime FROM offline_record ORDER BY id DESC LIMIT 100"));
    }

    public Map<String, Object> saveOfflineRecord(Map<String, Object> body) {
        String content = text(body.get("content"));
        if (!StringUtils.hasText(content)) throw new BusinessException(400, "请填写离线应急登记内容");
        jdbc.update("INSERT INTO offline_record(record_type, content, operator_name, status) VALUES(?,?,?, '待同步')",
                StringUtils.hasText(text(body.get("recordType"))) ? text(body.get("recordType")) : "应急登记", content,
                StringUtils.hasText(text(body.get("operatorName"))) ? text(body.get("operatorName")) : UserContext.require().getNickname());
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        return offlineRecords().stream().filter(r -> Integer.valueOf(id).equals(r.get("id"))).findFirst().orElse(null);
    }

    public Map<String, Object> syncOfflineRecord(Integer id) {
        int affected = jdbc.update("UPDATE offline_record SET status = '已同步', sync_time = NOW() WHERE id = ? AND status = '待同步'", id);
        if (affected == 0) throw new BusinessException(400, "记录不存在或已同步");
        return offlineRecords().stream().filter(r -> Integer.valueOf(id).equals(r.get("id"))).findFirst().orElse(null);
    }

    public List<Map<String, Object>> backupRecords() {
        return RowUtil.normalize(jdbc.queryForList(
                "SELECT id, backup_type AS backupType, backup_time AS backupTime, operator_name AS operatorName, status, restore_tested AS restoreTested, restore_time AS restoreTime, remark FROM backup_record ORDER BY id DESC LIMIT 50"));
    }

    public Map<String, Object> createBackup(Map<String, Object> body) {
        jdbc.update("INSERT INTO backup_record(backup_type, operator_name, status, remark) VALUES(?,?, '成功', ?)",
                StringUtils.hasText(text(body.get("backupType"))) ? text(body.get("backupType")) : "手动备份",
                UserContext.require().getNickname(), text(body.get("remark")));
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        return backupRecords().stream().filter(r -> Integer.valueOf(id).equals(r.get("id"))).findFirst().orElse(null);
    }

    public Map<String, Object> testRestore(Integer id) {
        int affected = jdbc.update("UPDATE backup_record SET restore_tested = 1, restore_time = NOW(), remark = CONCAT(COALESCE(remark,''), '；恢复演练成功') WHERE id = ?", id);
        if (affected == 0) throw new BusinessException(404, "备份记录不存在");
        return backupRecords().stream().filter(r -> Integer.valueOf(id).equals(r.get("id"))).findFirst().orElse(null);
    }

    // ===================== helpers =====================
    private String text(Object v) { return v == null ? null : String.valueOf(v).trim(); }
    private Integer toInt(Object v) { if (v == null || String.valueOf(v).isBlank()) return null; if (v instanceof Number n) return n.intValue(); try { return Integer.parseInt(String.valueOf(v).trim()); } catch (NumberFormatException e) { throw new BusinessException(400, "参数格式不正确"); } }
    private LocalDate parseDate(Object v) { if (v == null || String.valueOf(v).isBlank()) return null; try { return LocalDate.parse(String.valueOf(v).trim().substring(0, 10)); } catch (Exception e) { throw new BusinessException(400, "日期格式不正确"); } }
    private String normalizeDateTime(String v) { if (v == null) return null; String s = v.trim().replace('T', ' '); if (s.length() == 16) s += ":00"; return s; }
}
