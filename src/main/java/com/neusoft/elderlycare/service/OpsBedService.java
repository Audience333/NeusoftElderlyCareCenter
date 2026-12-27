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
 * 运营优化：床位全生命周期（类型/能力/故障/维修/消毒/隔离/特批/保留/居住状态）
 */
@Service
public class OpsBedService {

    private final JdbcTemplate jdbc;
    private final BedOpsService bedOpsService;
    private final StayService stayService;
    private final BedStateService bedStateService;

    public OpsBedService(JdbcTemplate jdbc, BedOpsService bedOpsService, StayService stayService, BedStateService bedStateService) {
        this.jdbc = jdbc;
        this.bedOpsService = bedOpsService;
        this.stayService = stayService;
        this.bedStateService = bedStateService;
    }

    // ===================== 房间/床位档案 =====================

    public List<Map<String, Object>> bedTypes() {
        return RowUtil.normalize(jdbc.queryForList(
                "SELECT id, type_code AS typeCode, type_name AS typeName, description, features FROM bed_type WHERE is_deleted = 0 ORDER BY id"));
    }

    public Map<String, Object> saveBedType(Map<String, Object> body) {
        Integer id = toInt(body.get("id"));
        String name = text(body.get("typeName"));
        if (!StringUtils.hasText(name)) throw new BusinessException(400, "床位类型名称不能为空");
        String code = StringUtils.hasText(text(body.get("typeCode"))) ? text(body.get("typeCode")) : "TYPE" + System.currentTimeMillis() / 1000;
        if (id != null) {
            jdbc.update("UPDATE bed_type SET type_code=?, type_name=?, description=?, features=? WHERE id=?", code, name, text(body.get("description")), text(body.get("features")), id);
        } else {
            jdbc.update("INSERT INTO bed_type(type_code, type_name, description, features) VALUES(?,?,?,?)", code, name, text(body.get("description")), text(body.get("features")));
            id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        }
        final int savedId = id;
        return bedTypes().stream().filter(t -> Integer.valueOf(savedId).equals(t.get("id"))).findFirst().orElse(null);
    }

    public List<Map<String, Object>> rooms() {
        return RowUtil.normalize(jdbc.queryForList(
                "SELECT r.id, r.room_floor AS roomFloor, r.room_no AS roomNo, r.room_type AS roomType, r.capacity, r.isolation_level AS isolationLevel, " +
                        "r.has_negative_pressure AS hasNegativePressure, r.gender_policy AS genderPolicy, r.care_zone AS careZone, " +
                        "r.price_level AS priceLevel, r.room_status AS roomStatus, r.remark, " +
                        "(SELECT COUNT(*) FROM bed b WHERE b.room_no = r.room_no AND b.is_active = 1 AND b.service_status <> 'SCRAPPED') AS bedCount " +
                        "FROM room r ORDER BY r.room_no"));
    }

    public Map<String, Object> saveRoom(Integer id, Map<String, Object> body) {
        int capacity = body.get("capacity") == null ? 1 : toInt(body.get("capacity"));
        if (capacity < 1) throw new BusinessException(400, "房间床位数至少为1");
        String roomType = StringUtils.hasText(text(body.get("roomType"))) ? text(body.get("roomType")) : "单人间";
        String isolationLevel = StringUtils.hasText(text(body.get("isolationLevel"))) ? text(body.get("isolationLevel")) : "NONE";
        int negative = isTrue(body.get("hasNegativePressure")) ? 1 : 0;
        String genderPolicy = StringUtils.hasText(text(body.get("genderPolicy"))) ? text(body.get("genderPolicy")) : "不限";
        String roomStatus = StringUtils.hasText(text(body.get("roomStatus"))) ? text(body.get("roomStatus")) : "正常";
        int affected = jdbc.update("UPDATE room SET room_type=?, capacity=?, isolation_level=?, has_negative_pressure=?, gender_policy=?, care_zone=?, price_level=?, room_status=?, remark=? WHERE id=?",
                roomType, capacity, isolationLevel, negative, genderPolicy, text(body.get("careZone")), text(body.get("priceLevel")), roomStatus, text(body.get("remark")), id);
        if (affected == 0) throw new BusinessException(404, "房间不存在");
        return rooms().stream().filter(r -> Integer.valueOf(id).equals(r.get("id"))).findFirst().orElse(null);
    }

    public List<Map<String, Object>> bedsOverview() {
        return RowUtil.normalize(jdbc.queryForList(
                "SELECT b.id AS bedId, b.bed_no AS bedNo, b.room_no AS roomNo, r.room_floor AS roomFloor, r.room_type AS roomType, r.capacity, " +
                        "r.isolation_level AS isolationLevel, r.has_negative_pressure AS hasNegativePressure, r.care_zone AS careZone, " +
                        "b.bed_status AS bedStatus, b.service_status AS serviceStatus, b.is_active AS isActive, b.bed_type_id AS bedTypeId, " +
                        "COALESCE(t.type_name, '标准护理床') AS bedTypeName, b.current_fault_id AS currentFaultId, b.last_disinfection_time AS lastDisinfectionTime, " +
                        "b.remarks, c.id AS customerId, c.customer_name AS customerName, c.stay_status AS customerStayStatus, c.isolation_type AS customerIsolationType " +
                        "FROM bed b LEFT JOIN room r ON r.room_no = b.room_no LEFT JOIN bed_type t ON t.id = b.bed_type_id " +
                        "LEFT JOIN customer c ON c.bed_id = b.id AND c.is_deleted = 0 ORDER BY b.room_no, b.bed_no"));
    }

    public Map<String, Object> saveBed(Integer id, Map<String, Object> body) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM bed WHERE id = ?", id);
        if (rows.isEmpty()) throw new BusinessException(404, "床位不存在");
        Map<String, Object> bed = rows.get(0);
        Integer typeId = toInt(body.get("bedTypeId"));
        String remarks = body.containsKey("remarks") ? text(body.get("remarks")) : (bed.get("remarks") == null ? null : String.valueOf(bed.get("remarks")));
        Integer isActive = body.get("isActive") == null ? ((Number) bed.get("is_active")).intValue() : (isTrue(body.get("isActive")) ? 1 : 0);
        String newService = bed.get("service_status") == null ? "NORMAL" : String.valueOf(bed.get("service_status"));
        String oldStatus = "bed_status=" + bed.get("bed_status") + ",service_status=" + newService;
        if (body.get("serviceStatus") != null && List.of("NORMAL", "DISABLED").contains(String.valueOf(body.get("serviceStatus")))) {
            newService = String.valueOf(body.get("serviceStatus"));
        }
        if (isActive == 0) newService = "DISABLED";
        if (isActive == 1 && "DISABLED".equals(bed.get("service_status"))) newService = "NORMAL";
        jdbc.update("UPDATE bed SET bed_type_id = COALESCE(?, bed_type_id), remarks = ?, is_active = ?, service_status = ? WHERE id = ?",
                typeId, remarks, isActive, newService, id);
        bedOpsService.logBedStatus(id, oldStatus, "service_status=" + newService + ",is_active=" + isActive, "管理员维护床位档案");
        return bedsOverview().stream().filter(b -> Integer.valueOf(id).equals(b.get("bedId"))).findFirst().orElse(null);
    }

    // ===================== 故障报修与维修验收 =====================

    public List<Map<String, Object>> listFaults(String status) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT f.id, f.bed_id AS bedId, f.room_no AS roomNo, r.room_floor AS roomFloor, b.bed_no AS bedNo, f.customer_id AS customerId, " +
                        "c.customer_name AS customerName, f.fault_part AS faultPart, f.severity, f.description, f.status, f.reporter_name AS reporterName, " +
                        "f.report_time AS reportTime, f.repairer_name AS repairerName, f.repair_start_time AS repairStartTime, f.repair_finish_time AS repairFinishTime, " +
                        "f.cost, f.repair_result AS repairResult, f.acceptance_by AS acceptanceBy, f.acceptance_time AS acceptanceTime, f.acceptance_result AS acceptanceResult, " +
                        "f.remark, b.service_status AS bedServiceStatus, b.bed_status AS bedStatus " +
                        "FROM bed_fault f JOIN bed b ON b.id = f.bed_id LEFT JOIN room r ON r.room_no = f.room_no LEFT JOIN customer c ON c.id = f.customer_id " +
                        "WHERE f.is_deleted = 0 ");
        if (StringUtils.hasText(status)) {
            sql.append(" AND f.status = ? ");
            args.add(status.trim());
        }
        sql.append(" ORDER BY f.id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public List<Map<String, Object>> faultLogs(Integer faultId) {
        return RowUtil.normalize(jdbc.queryForList(
                "SELECT id, fault_id AS faultId, action, operator_name AS operatorName, remark, create_time AS createTime FROM bed_fault_log WHERE fault_id = ? ORDER BY id DESC", faultId));
    }

    private Map<String, Object> findFault(Integer id) {
        return listFaults(null).stream().filter(f -> Integer.valueOf(id).equals(f.get("id"))).findFirst().orElseThrow(() -> new BusinessException(404, "故障单不存在"));
    }

    private void faultLog(Integer faultId, String action, String remark) {
        UserContext.LoginUser user = UserContext.require();
        jdbc.update("INSERT INTO bed_fault_log(fault_id, action, operator_id, operator_name, remark) VALUES(?,?,?,?,?)",
                faultId, action, user.getId(), user.getNickname(), remark);
    }

    @Transactional
    public Map<String, Object> reportFault(Map<String, Object> body) {
        Integer bedId = toInt(body.get("bedId"));
        if (bedId == null) throw new BusinessException(400, "请选择故障床位");
        List<Map<String, Object>> beds = jdbc.queryForList("SELECT * FROM bed WHERE id = ?", bedId);
        if (beds.isEmpty()) throw new BusinessException(404, "床位不存在");
        Map<String, Object> bed = beds.get(0);
        String part = text(body.get("faultPart"));
        String desc = text(body.get("description"));
        if (!StringUtils.hasText(part) || !StringUtils.hasText(desc)) throw new BusinessException(400, "请填写故障部位和故障描述");
        String severity = StringUtils.hasText(text(body.get("severity"))) ? text(body.get("severity")) : "一般";
        if (!List.of("一般", "重要", "紧急").contains(severity)) throw new BusinessException(400, "故障等级不正确");
        Integer openFaults = jdbc.queryForObject("SELECT COUNT(*) FROM bed_fault WHERE bed_id = ? AND is_deleted = 0 AND status NOT IN ('已完成','已报废')", Integer.class, bedId);
        if (openFaults != null && openFaults > 0) throw new BusinessException(400, "该床位已有未闭环的故障单，请先处理后再报修");
        // 当前住客以床位当前占用周期为准（已退住客户的旧 bed_id 不再被误认为住客）
        List<Map<String, Object>> occupants = jdbc.queryForList(
                "SELECT c.id, c.customer_name AS customerName, c.isolation_type AS isolationType FROM bed b JOIN stay s ON s.id = b.current_stay_id "
                        + "JOIN customer c ON c.id = s.customer_id WHERE b.id = ? AND s.status IN ('IN_RESIDENCE','OUT','HOSPITAL') AND c.is_deleted = 0 LIMIT 1", bedId);
        Map<String, Object> occupant = occupants.isEmpty() ? null : occupants.get(0);
        UserContext.LoginUser user = UserContext.require();
        jdbc.update("INSERT INTO bed_fault(bed_id, room_no, customer_id, fault_part, severity, description, status, reporter_id, reporter_name) VALUES(?,?,?,?,?,?, '待受理', ?, ?)",
                bedId, bed.get("room_no"), occupant == null ? null : occupant.get("id"), part, severity, desc, user.getId(), user.getNickname());
        Integer faultId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        String oldStatus = "bed_status=" + bed.get("bed_status") + ",service_status=" + bed.get("service_status");
        String serviceStatus = occupant != null ? "FAULT_PENDING" : "MAINTENANCE";
        jdbc.update("UPDATE bed SET service_status = ?, current_fault_id = ? WHERE id = ?", serviceStatus, faultId, bedId);
        bedOpsService.logBedStatus(bedId, oldStatus, "bed_status=" + bed.get("bed_status") + ",service_status=" + serviceStatus, "床位报修：" + part);
        faultLog(faultId, "报修", severity + "：" + desc);
        if (occupant != null) {
            String evSeverity = "紧急".equals(severity) ? "紧急" : "重要".equals(severity) ? "重要" : "一般";
            jdbc.update("INSERT INTO nurse_event(customer_id, event_type, severity, description, status, create_by) VALUES(?, '床位故障', ?, ?, '待处理', ?)",
                    occupant.get("id"), evSeverity, "床位【" + bed.get("bed_no") + "】故障（" + part + "），需紧急评估并转移老人", user.getId());
            bedOpsService.notifyFamily((Integer) occupant.get("id"), "床位故障", "床位维修与调整提醒",
                    "老人当前床位出现故障，中心已启动应急处理，将尽快为老人安排合适的床位，请保持电话畅通。");
        }
        return findFault(faultId);
    }

    public Map<String, Object> acceptFault(Integer id, Map<String, Object> body) {
        Map<String, Object> fault = findFault(id);
        if (!List.of("待受理", "已受理").contains(String.valueOf(fault.get("status")))) throw new BusinessException(400, "该故障单当前状态不可受理");
        UserContext.LoginUser repairUser = UserContext.require();
        String repairer = StringUtils.hasText(text(body.get("repairerName"))) ? text(body.get("repairerName")) : repairUser.getNickname();
        jdbc.update("UPDATE bed_fault SET status = '维修中', repairer_name = ?, repairer_id = COALESCE(repairer_id, ?), repair_start_time = NOW() WHERE id = ?",
                repairer, repairUser.getId(), id);
        faultLog(id, "开始维修", "维修人：" + repairer);
        return findFault(id);
    }

    public Map<String, Object> completeRepair(Integer id, Map<String, Object> body) {
        Map<String, Object> fault = findFault(id);
        if (!List.of("待受理", "已受理", "维修中").contains(String.valueOf(fault.get("status")))) throw new BusinessException(400, "该故障单当前状态不可提交维修完成");
        String result = text(body.get("repairResult"));
        if (!StringUtils.hasText(result)) result = "已维修完成";
        BigDecimal cost = parseDecimal(body.get("cost"));
        if (body.get("cost") != null && cost.compareTo(BigDecimal.ZERO) < 0) throw new BusinessException(400, "维修费用不能为负数");
        UserContext.LoginUser repairUser = UserContext.require();
        jdbc.update("UPDATE bed_fault SET status = '待验收', repair_result = ?, cost = ?, repair_finish_time = NOW(), repairer_name = COALESCE(repairer_name, ?), repairer_id = COALESCE(repairer_id, ?) WHERE id = ?",
                result, cost, repairUser.getNickname(), repairUser.getId(), id);
        faultLog(id, "维修完成", result);
        return findFault(id);
    }

    @Transactional
    public Map<String, Object> acceptRepair(Integer id, Map<String, Object> body) {
        Map<String, Object> fault = findFault(id);
        if (!"待验收".equals(String.valueOf(fault.get("status")))) throw new BusinessException(400, "只有待验收的故障单可以验收");
        UserContext.LoginUser acceptor = UserContext.require();
        List<Map<String, Object>> faultRow = jdbc.queryForList("SELECT repairer_id FROM bed_fault WHERE id = ?", id);
        if (!faultRow.isEmpty() && faultRow.get(0).get("repairer_id") != null
                && ((Number) faultRow.get(0).get("repairer_id")).intValue() == acceptor.getId()) {
            throw new BusinessException(403, "维修人与验收人不能为同一人，请由护士长/质控/院长等另一账号验收");
        }
        String result = text(body.get("acceptanceResult"));
        String remark = text(body.get("remark"));
        UserContext.LoginUser user = UserContext.require();
        if (!"合格".equals(result)) {
            jdbc.update("UPDATE bed_fault SET status = '维修中', acceptance_by = ?, acceptance_time = NOW(), acceptance_result = ? WHERE id = ?",
                    user.getNickname(), "不合格：" + (remark == null ? "" : remark), id);
            faultLog(id, "验收不合格", remark);
            return findFault(id);
        }
        Integer bedId = ((Number) fault.get("bedId")).intValue();
        Map<String, Object> bed = jdbc.queryForMap("SELECT * FROM bed WHERE id = ?", bedId);
        if (Integer.valueOf(2).equals(((Number) bed.get("bed_status")).intValue()) || Integer.valueOf(3).equals(((Number) bed.get("bed_status")).intValue())) {
            throw new BusinessException(400, "床位仍登记有人/外出，请先完成老人转移或退住后再验收");
        }
        String oldStatus = "bed_status=" + bed.get("bed_status") + ",service_status=" + bed.get("service_status");
        jdbc.update("UPDATE bed_fault SET status = '已完成', acceptance_by = ?, acceptance_time = NOW(), acceptance_result = '合格', remark = COALESCE(?, remark) WHERE id = ?",
                user.getNickname(), remark, id);
        jdbc.update("UPDATE bed SET bed_status = 1, service_status = 'CLEANING', current_fault_id = NULL WHERE id = ?", bedId);
        bedOpsService.createCleaningRecord(bedId, "NORMAL", "故障维修验收合格后待清洁消毒");
        bedOpsService.logBedStatus(bedId, oldStatus, "bed_status=1,service_status=CLEANING", "维修验收合格，进入待清洁消毒");
        faultLog(id, "验收合格", "维修验收合格，待清洁消毒后恢复使用");
        return findFault(id);
    }

    @Transactional
    public Map<String, Object> scrapFault(Integer id, Map<String, Object> body) {
        Map<String, Object> fault = findFault(id);
        if ("已完成".equals(String.valueOf(fault.get("status"))) || "已报废".equals(String.valueOf(fault.get("status")))) {
            throw new BusinessException(400, "该故障单已结束");
        }
        Integer bedId = ((Number) fault.get("bedId")).intValue();
        Map<String, Object> bed = jdbc.queryForMap("SELECT * FROM bed WHERE id = ?", bedId);
        if (Integer.valueOf(2).equals(((Number) bed.get("bed_status")).intValue()) || Integer.valueOf(3).equals(((Number) bed.get("bed_status")).intValue())) {
            throw new BusinessException(400, "床位仍登记有人/外出，请先转移老人或办理退住");
        }
        String reason = StringUtils.hasText(text(body.get("reason"))) ? text(body.get("reason")) : "无法维修，批准报废";
        UserContext.LoginUser user = UserContext.require();
        String oldStatus = "bed_status=" + bed.get("bed_status") + ",service_status=" + bed.get("service_status");
        jdbc.update("UPDATE bed_fault SET status = '已报废', acceptance_by = ?, acceptance_time = NOW(), acceptance_result = ? WHERE id = ?",
                user.getNickname(), "报废：" + reason, id);
        jdbc.update("UPDATE bed SET bed_status = 1, service_status = 'SCRAPPED', is_active = 0, current_fault_id = NULL WHERE id = ?", bedId);
        bedOpsService.logBedStatus(bedId, oldStatus, "bed_status=1,service_status=SCRAPPED,is_active=0", "床位报废：" + reason);
        faultLog(id, "报废", reason);
        return findFault(id);
    }

    @Transactional
    public Map<String, Object> transferForFault(Integer faultId, Map<String, Object> body) {
        Map<String, Object> fault = findFault(faultId);
        Integer customerId = fault.get("customerId") == null ? null : ((Number) fault.get("customerId")).intValue();
        if (customerId == null) throw new BusinessException(400, "该故障床当前无人居住，无需转移");
        Integer newBedId = toInt(body.get("newBedId"));
        if (newBedId == null) throw new BusinessException(400, "请选择新床位");
        Map<String, Object> stay = stayService.requireInHouse(customerId);
        Long stayId = ((Number) stay.get("id")).longValue();
        Integer oldBedId = stay.get("current_bed_id") == null ? null : ((Number) stay.get("current_bed_id")).intValue();
        if (!((Number) fault.get("bedId")).equals(oldBedId)) throw new BusinessException(400, "客户当前床位已发生变化，请刷新后重试");
        if (java.util.Objects.equals(oldBedId, newBedId)) throw new BusinessException(400, "新床位不能与原床位相同");
        Map<String, Object> customer = jdbc.queryForMap("SELECT * FROM customer WHERE id = ?", customerId);
        Integer sex = customer.get("customer_sex") == null ? null : ((Number) customer.get("customer_sex")).intValue();
        bedStateService.assertAssignable(newBedId, sex);
        String isolationType = customer.get("isolation_type") == null ? null : String.valueOf(customer.get("isolation_type"));
        if (StringUtils.hasText(isolationType)) {
            List<Map<String, Object>> newBedRows = jdbc.queryForList("SELECT r.capacity, r.has_negative_pressure FROM bed b JOIN room r ON r.room_no = b.room_no WHERE b.id = ?", newBedId);
            if (newBedRows.isEmpty() || !roomMatchesIsolation(newBedRows.get(0), isolationType)) {
                throw new BusinessException(400, "新床位/房间不满足当前隔离要求（空气隔离需负压单人房，其他隔离需单人房）");
            }
        }
        UserContext.LoginUser user = UserContext.require();
        // 统一走入住周期换床：旧故障床保留 FAULT_PENDING，新床占用，占用记录与客户床位同步
        stayService.onBedChanged(stayId, newBedId, "床位故障应急调换（故障单#" + faultId + "）");
        jdbc.update("UPDATE bed SET service_status = 'FAULT_PENDING', bed_status = 1, current_stay_id = NULL, hold_expire_date = NULL WHERE id = ?", oldBedId);
        Map<String, Object> newBed = jdbc.queryForMap("SELECT b.*, r.capacity, r.has_negative_pressure FROM bed b LEFT JOIN room r ON r.room_no = b.room_no WHERE b.id = ?", newBedId);
        jdbc.update("UPDATE bed_fault SET remark = CONCAT(COALESCE(remark,''), ' 已应急调换至床位 ', ?) WHERE id = ?", newBed.get("bed_no"), faultId);
        faultLog(faultId, "应急调换", "客户【" + customer.get("customer_name") + "】由故障床调换至【" + newBed.get("bed_no") + "】，操作人：" + user.getNickname());
        bedOpsService.notifyFamily(customerId, "床位调整", "床位调整通知",
                "因原床位故障，老人【" + customer.get("customer_name") + "】已调整至 " + newBed.get("room_no") + " 房 " + newBed.get("bed_no") + " 床位，如有疑问请联系中心。");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("fault", findFault(faultId));
        result.put("newBed", RowUtil.normalizeOne(newBed));
        return result;
    }

    // ===================== 清洁/终末消毒 =====================

    public List<Map<String, Object>> listCleanings(String status) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT cr.id, cr.bed_id AS bedId, b.bed_no AS bedNo, b.room_no AS roomNo, r.room_floor AS roomFloor, cr.cleaning_type AS cleaningType, " +
                        "cr.method, cr.operator_name AS operatorName, cr.start_time AS startTime, cr.finish_time AS finishTime, cr.inspector_name AS inspectorName, " +
                        "cr.inspect_time AS inspectTime, cr.status, cr.remark, b.service_status AS bedServiceStatus, b.bed_status AS bedStatus " +
                        "FROM bed_cleaning_record cr JOIN bed b ON b.id = cr.bed_id LEFT JOIN room r ON r.room_no = b.room_no WHERE 1=1 ");
        if (StringUtils.hasText(status)) {
            sql.append(" AND cr.status = ? ");
            args.add(status.trim());
        }
        sql.append(" ORDER BY cr.id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    private Map<String, Object> findCleaning(Integer id) {
        return listCleanings(null).stream().filter(c -> Integer.valueOf(id).equals(c.get("id"))).findFirst().orElseThrow(() -> new BusinessException(404, "清洁消毒记录不存在"));
    }

    @Transactional
    public Map<String, Object> createCleaning(Map<String, Object> body) {
        Integer bedId = toInt(body.get("bedId"));
        if (bedId == null) throw new BusinessException(400, "请选择床位");
        Map<String, Object> bed = jdbc.queryForMap("SELECT * FROM bed WHERE id = ?", bedId);
        String type = "TERMINAL".equals(text(body.get("cleaningType"))) ? "TERMINAL" : "NORMAL";
        String oldStatus = "bed_status=" + bed.get("bed_status") + ",service_status=" + bed.get("service_status");
        String service = "TERMINAL".equals(type) ? "DISINFECTING" : "CLEANING";
        jdbc.update("INSERT INTO bed_cleaning_record(bed_id, cleaning_type, method, operator_name, status, remark) VALUES(?,?,?,?, '待执行', ?)",
                bedId, type, text(body.get("method")), UserContext.require().getNickname(), text(body.get("remark")));
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        jdbc.update("UPDATE bed SET service_status = ? WHERE id = ?", service, bedId);
        bedOpsService.logBedStatus(bedId, oldStatus, "service_status=" + service, "创建清洁消毒任务");
        return findCleaning(id);
    }

    public Map<String, Object> finishCleaning(Integer id, Map<String, Object> body) {
        Map<String, Object> record = findCleaning(id);
        if (!List.of("待执行", "不合格").contains(String.valueOf(record.get("status")))) throw new BusinessException(400, "该清洁任务当前状态不可提交");
        UserContext.LoginUser cleaner = UserContext.require();
        jdbc.update("UPDATE bed_cleaning_record SET status = '待验收', finish_time = NOW(), operator_id = COALESCE(operator_id, ?), operator_name = COALESCE(?, operator_name, ?), method = COALESCE(?, method), remark = COALESCE(?, remark) WHERE id = ?",
                cleaner.getId(), text(body.get("operatorName")), cleaner.getNickname(), text(body.get("method")), text(body.get("remark")), id);
        return findCleaning(id);
    }

    @Transactional
    public Map<String, Object> inspectCleaning(Integer id, Map<String, Object> body) {
        Map<String, Object> record = findCleaning(id);
        if (!List.of("待验收", "不合格").contains(String.valueOf(record.get("status")))) throw new BusinessException(400, "只有待验收的清洁任务可以验收");
        String result = text(body.get("result"));
        String remark = text(body.get("remark"));
        UserContext.LoginUser user = UserContext.require();
        Integer bedId = ((Number) record.get("bedId")).intValue();
        List<Map<String, Object>> opRows = jdbc.queryForList("SELECT operator_id FROM bed_cleaning_record WHERE id = ?", id);
        if (!opRows.isEmpty() && opRows.get(0).get("operator_id") != null
                && ((Number) opRows.get(0).get("operator_id")).intValue() == user.getId()) {
            throw new BusinessException(403, "清洁执行人与验收人不能为同一人，请由护士长/质控/院长等另一账号验收");
        }
        Map<String, Object> bed = jdbc.queryForMap("SELECT * FROM bed WHERE id = ?", bedId);
        String service = bed.get("service_status") == null ? "" : String.valueOf(bed.get("service_status"));
        if (!"CLEANING".equals(service) && !"DISINFECTING".equals(service)) {
            throw new BusinessException(400, "床位当前不处于待清洁/待终末消毒状态（当前服务状态：" + service + "），不能验收该清洁任务");
        }
        if (!"合格".equals(result)) {
            jdbc.update("UPDATE bed_cleaning_record SET status = '不合格', inspector_id = ?, inspector_name = ?, inspect_time = NOW(), remark = ? WHERE id = ?",
                    user.getId(), user.getNickname(), remark, id);
            return findCleaning(id);
        }
        String oldStatus = "bed_status=" + bed.get("bed_status") + ",service_status=" + bed.get("service_status");
        jdbc.update("UPDATE bed_cleaning_record SET status = '合格', inspector_id = ?, inspector_name = ?, inspect_time = NOW(), remark = ? WHERE id = ?",
                user.getId(), user.getNickname(), remark, id);
        if (Integer.valueOf(1).equals(((Number) bed.get("bed_status")).intValue()) && bed.get("current_stay_id") == null) {
            jdbc.update("UPDATE bed SET service_status = 'NORMAL', last_disinfection_time = NOW() WHERE id = ? AND service_status IN ('CLEANING','DISINFECTING')", bedId);
            bedOpsService.logBedStatus(bedId, oldStatus, "bed_status=1,service_status=NORMAL", "清洁/终末消毒验收合格，床位恢复可用");
        } else {
            bedOpsService.logBedStatus(bedId, oldStatus, oldStatus, "清洁/终末消毒验收合格（床位当前仍被占用，未恢复为空闲）");
        }
        return findCleaning(id);
    }

    // ===================== 隔离评估与特批 =====================

    public List<Map<String, Object>> listIsolations(String status) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT i.id, i.customer_id AS customerId, c.customer_name AS customerName, c.room_no AS roomNo, b.bed_no AS bedNo, i.bed_id AS bedId, " +
                        "i.isolation_type AS isolationType, i.pathogen, i.start_date AS startDate, i.end_date AS endDate, i.status, " +
                        "i.assessor_name AS assessorName, i.approver_name AS approverName, i.create_time AS createTime, i.release_time AS releaseTime, " +
                        "i.release_reason AS releaseReason, i.remark FROM isolation_assessment i JOIN customer c ON c.id = i.customer_id " +
                        "LEFT JOIN bed b ON b.id = i.bed_id WHERE 1=1 ");
        if (StringUtils.hasText(status)) {
            sql.append(" AND i.status = ? ");
            args.add(status.trim());
        }
        sql.append(" ORDER BY i.id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    private boolean roomMatchesIsolation(Map<String, Object> room, String isolationType) {
        int capacity = room.get("capacity") == null ? 99 : ((Number) room.get("capacity")).intValue();
        int negative = room.get("has_negative_pressure") == null ? 0 : ((Number) room.get("has_negative_pressure")).intValue();
        if ("AIRBORNE".equals(isolationType)) {
            return negative == 1 && capacity <= 1;
        }
        return capacity <= 1;
    }

    @Transactional
    public Map<String, Object> saveIsolation(Map<String, Object> body) {
        Integer customerId = toInt(body.get("customerId"));
        String type = text(body.get("isolationType"));
        List<String> allowed = List.of("AIRBORNE", "DROPLET", "CONTACT", "PROTECTIVE", "MDRO", "FEVER");
        if (customerId == null || !allowed.contains(type)) throw new BusinessException(400, "请选择客户和正确的隔离类型");
        List<Map<String, Object>> stayRows = jdbc.queryForList(
                "SELECT * FROM stay WHERE customer_id = ? AND status IN ('IN_RESIDENCE','OUT','HOSPITAL') ORDER BY id DESC LIMIT 1", customerId);
        if (stayRows.isEmpty()) throw new BusinessException(400, "该客户当前不在住，不能登记隔离评估");
        Long stayId = ((Number) stayRows.get(0).get("id")).longValue();
        Integer bedId = stayRows.get(0).get("current_bed_id") == null ? null : ((Number) stayRows.get(0).get("current_bed_id")).intValue();
        if (bedId == null) throw new BusinessException(400, "该客户尚未分配床位");
        Integer active = jdbc.queryForObject("SELECT COUNT(*) FROM isolation_assessment WHERE customer_id = ? AND status = '隔离中'", Integer.class, customerId);
        if (active != null && active > 0) throw new BusinessException(400, "该客户已有生效中的隔离评估");
        List<Map<String, Object>> rooms = jdbc.queryForList(
                "SELECT r.* FROM bed b JOIN room r ON r.room_no = b.room_no WHERE b.id = ?", bedId);
        if (rooms.isEmpty()) throw new BusinessException(404, "床位房间信息不存在");
        boolean matched = roomMatchesIsolation(rooms.get(0), type);
        if (!matched) {
            Integer override = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM special_approval WHERE approval_type = 'ISOLATION' AND customer_id = ? AND status = '已通过' AND (effective_until IS NULL OR effective_until >= CURDATE())",
                    Integer.class, customerId);
            if (override == null || override == 0) {
                throw new BusinessException(400, type + " 隔离要求不满足：空气传播需负压隔离单人房，其他隔离需单人房；请先调换至隔离房或提交特批");
            }
        }
        LocalDate start = parseDate(body.get("startDate"));
        if (start == null) start = LocalDate.now();
        LocalDate end = parseDate(body.get("endDate"));
        if (end != null && end.isBefore(start)) throw new BusinessException(400, "隔离结束日期不能早于开始日期");
        UserContext.LoginUser user = UserContext.require();
        jdbc.update("INSERT INTO isolation_assessment(customer_id, bed_id, isolation_type, pathogen, start_date, end_date, status, assessor_id, assessor_name, approver_name, remark, stay_id) VALUES(?,?,?,?,?,?, '隔离中', ?, ?, ?, ?, ?)",
                customerId, bedId, type, text(body.get("pathogen")), start, end, user.getId(), user.getNickname(), text(body.get("approverName")), text(body.get("remark")), stayId);
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        jdbc.update("UPDATE customer SET isolation_type = ? WHERE id = ?", type, customerId);
        bedOpsService.notifyFamily(customerId, "隔离安排", "隔离照护安排通知",
                "为保障老人及同住长者安全，中心已按隔离要求为老人安排照护，请配合探视和防护安排，具体可联系护士站了解。");
        return listIsolations(null).stream().filter(i -> Integer.valueOf(id).equals(i.get("id"))).findFirst().orElse(null);
    }

    @Transactional
    public Map<String, Object> releaseIsolation(Integer id, Map<String, Object> body) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM isolation_assessment WHERE id = ?", id);
        if (rows.isEmpty()) throw new BusinessException(404, "隔离评估不存在");
        Map<String, Object> iso = rows.get(0);
        if (!"隔离中".equals(String.valueOf(iso.get("status")))) throw new BusinessException(400, "该隔离评估已解除");
        Integer customerId = ((Number) iso.get("customer_id")).intValue();
        jdbc.update("UPDATE isolation_assessment SET status = '已解除', release_time = NOW(), release_reason = ? WHERE id = ?",
                StringUtils.hasText(text(body.get("releaseReason"))) ? text(body.get("releaseReason")) : "隔离期满/医嘱解除", id);
        jdbc.update("UPDATE customer SET isolation_type = NULL WHERE id = ?", customerId);
        List<Map<String, Object>> custRows = jdbc.queryForList(
                "SELECT current_bed_id AS bed_id FROM stay WHERE customer_id = ? AND status IN ('IN_RESIDENCE','OUT','HOSPITAL') ORDER BY id DESC LIMIT 1", customerId);
        if (!custRows.isEmpty() && custRows.get(0).get("bed_id") != null) {
            Integer bedId = ((Number) custRows.get(0).get("bed_id")).intValue();
            List<Map<String, Object>> bed = jdbc.queryForList("SELECT * FROM bed WHERE id = ?", bedId);
            // 隔离解除时若床位已空出（无当前占用周期）需终末消毒；客户仍在住则不消毒
            if (!bed.isEmpty() && Integer.valueOf(1).equals(((Number) bed.get(0).get("bed_status")).intValue())
                    && "NORMAL".equals(String.valueOf(bed.get(0).get("service_status")))
                    && bed.get(0).get("current_stay_id") == null) {
                String oldStatus = "bed_status=" + bed.get(0).get("bed_status") + ",service_status=" + bed.get(0).get("service_status");
                jdbc.update("UPDATE bed SET service_status = 'DISINFECTING' WHERE id = ?", bedId);
                bedOpsService.createCleaningRecord(bedId, "TERMINAL", "隔离解除后终末消毒");
                bedOpsService.logBedStatus(bedId, oldStatus, "bed_status=1,service_status=DISINFECTING", "隔离解除，待终末消毒");
            }
        }
        bedOpsService.notifyFamily(customerId, "隔离安排", "隔离措施解除通知", "老人隔离照护措施已解除，感谢您的配合。");
        return listIsolations(null).stream().filter(i -> Integer.valueOf(id).equals(i.get("id"))).findFirst().orElse(null);
    }

    public List<Map<String, Object>> listOverrides(String status) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT o.id, o.approval_type AS approvalType, o.customer_id AS customerId, c.customer_name AS customerName, o.bed_id AS bedId, " +
                        "b.bed_no AS bedNo, o.reason, o.status, o.apply_time AS applyTime, au.nickname AS applyByName, o.audit_by AS auditBy, " +
                        "o.audit_time AS auditTime, o.audit_remark AS auditRemark, o.effective_until AS effectiveUntil " +
                        "FROM special_approval o LEFT JOIN customer c ON c.id = o.customer_id LEFT JOIN bed b ON b.id = o.bed_id " +
                        "LEFT JOIN `user` au ON au.id = o.apply_by WHERE 1=1 ");
        if (StringUtils.hasText(status)) {
            sql.append(" AND o.status = ? ");
            args.add(status.trim());
        }
        sql.append(" ORDER BY o.id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> saveOverride(Map<String, Object> body) {
        Integer customerId = toInt(body.get("customerId"));
        String type = StringUtils.hasText(text(body.get("approvalType"))) ? text(body.get("approvalType")) : "ISOLATION";
        String reason = text(body.get("reason"));
        if (customerId == null || !StringUtils.hasText(reason)) throw new BusinessException(400, "请选择客户并填写特批原因");
        UserContext.LoginUser user = UserContext.require();
        jdbc.update("INSERT INTO special_approval(approval_type, customer_id, bed_id, reason, status, apply_by, effective_until) VALUES(?,?,?,?, '待审批', ?, ?)",
                type, customerId, toInt(body.get("bedId")), reason, user.getId(), parseDate(body.get("effectiveUntil")));
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        return listOverrides(null).stream().filter(o -> Integer.valueOf(id).equals(o.get("id"))).findFirst().orElse(null);
    }

    public Map<String, Object> auditOverride(Integer id, Map<String, Object> body) {
        Integer result = toInt(body.get("auditStatus"));
        if (result == null || (result != 1 && result != 2)) throw new BusinessException(400, "审批结果只能为通过(1)或拒绝(2)");
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM special_approval WHERE id = ?", id);
        if (rows.isEmpty()) throw new BusinessException(404, "特批申请不存在");
        if (!"待审批".equals(String.valueOf(rows.get(0).get("status")))) throw new BusinessException(400, "该特批申请已审批");
        UserContext.LoginUser approver = UserContext.require();
        Object applyBy = rows.get(0).get("apply_by");
        if (applyBy != null && ((Number) applyBy).intValue() == approver.getId()) {
            throw new BusinessException(403, "审批人不能是特批申请人本人");
        }
        jdbc.update("UPDATE special_approval SET status = ?, audit_by = ?, audit_time = NOW(), audit_remark = ? WHERE id = ?",
                result == 1 ? "已通过" : "已拒绝", approver.getNickname(), text(body.get("auditRemark")), id);
        return listOverrides(null).stream().filter(o -> Integer.valueOf(id).equals(o.get("id"))).findFirst().orElse(null);
    }

    // ===================== 居住状态与保留床位 =====================

    public List<Map<String, Object>> listStays(String customerName, String stayStatus) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT c.id AS customerId, c.customer_name AS customerName, c.customer_age AS customerAge, c.customer_sex AS customerSex, " +
                        "c.room_no AS roomNo, b.bed_no AS bedNo, c.checkin_date AS checkinDate, c.expiration_date AS expirationDate, " +
                        "c.stay_status AS stayStatus, c.stay_type AS stayType, c.admission_source AS admissionSource, c.isolation_type AS isolationType, " +
                        "COALESCE(l.level_name, '未设置') AS levelName, COALESCE(u.nickname, '未分配') AS userName, c.contact_tel AS contactTel " +
                        "FROM customer c LEFT JOIN bed b ON b.id = c.bed_id LEFT JOIN nurselevel l ON l.id = c.level_id LEFT JOIN `user` u ON u.id = c.user_id " +
                        "WHERE c.is_deleted = 0 ");
        if (StringUtils.hasText(customerName)) {
            sql.append(" AND c.customer_name LIKE ? ");
            args.add("%" + customerName.trim() + "%");
        }
        if (StringUtils.hasText(stayStatus)) {
            sql.append(" AND c.stay_status = ? ");
            args.add(stayStatus.trim());
        }
        sql.append(" ORDER BY c.id");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> updateStay(Integer customerId, Map<String, Object> body) {
        throw new BusinessException(410, "该入口已下线：居住状态只能通过入住登记、外出/回院、退住结算流程变更");
    }

    // __HOLD_METHODS__
    public List<Map<String, Object>> listHolds(String status) {
        jdbc.update("UPDATE bed_hold SET status = '已到期' WHERE status = '生效中' AND end_date < CURDATE()");
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT h.id, h.customer_id AS customerId, c.customer_name AS customerName, c.room_no AS roomNo, h.bed_id AS bedId, b.bed_no AS bedNo, " +
                        "h.hold_type AS holdType, h.start_date AS startDate, h.end_date AS endDate, h.fee, h.status, h.remark, h.create_time AS createTime " +
                        "FROM bed_hold h JOIN customer c ON c.id = h.customer_id LEFT JOIN bed b ON b.id = h.bed_id WHERE 1=1 ");
        if (StringUtils.hasText(status)) {
            sql.append(" AND h.status = ? ");
            args.add(status.trim());
        }
        sql.append(" ORDER BY h.id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    @Transactional
    public Map<String, Object> saveHold(Integer userId, Map<String, Object> body) {
        Integer customerId = toInt(body.get("customerId"));
        if (customerId == null) throw new BusinessException(400, "请选择客户");
        Map<String, Object> stay = stayService.requireInHouse(customerId);
        Long stayId = ((Number) stay.get("id")).longValue();
        Map<String, Object> customer = jdbc.queryForMap("SELECT id, customer_name FROM customer WHERE id = ?", customerId);
        LocalDate start = parseDate(body.get("startDate"));
        LocalDate end = parseDate(body.get("endDate"));
        if (start == null) start = LocalDate.now();
        if (end == null || end.isBefore(start)) throw new BusinessException(400, "请选择正确的保留截止日期");
        Integer bedId = toInt(body.get("bedId"));
        if (bedId == null && stay.get("current_bed_id") != null) bedId = ((Number) stay.get("current_bed_id")).intValue();
        if (bedId == null) throw new BusinessException(400, "请选择要保留/锁定的床位");
        Integer overlaps = jdbc.queryForObject("SELECT COUNT(*) FROM bed_hold WHERE bed_id = ? AND status = '生效中' AND start_date <= ? AND end_date >= ?",
                Integer.class, bedId, end, start);
        if (overlaps != null && overlaps > 0) throw new BusinessException(400, "该床位在所选期间已有生效中的保留/预约记录");
        String type = StringUtils.hasText(text(body.get("holdType"))) ? text(body.get("holdType")) : "保留床位";
        BigDecimal fee = parseDecimal(body.get("fee"));
        if (fee.compareTo(BigDecimal.ZERO) < 0) throw new BusinessException(400, "保留费用不能为负数");
        List<Map<String, Object>> beds = jdbc.queryForList("SELECT id, bed_status, current_stay_id, service_status FROM bed WHERE id = ?", bedId);
        if (beds.isEmpty()) throw new BusinessException(404, "床位不存在");
        Map<String, Object> bed = beds.get(0);
        Long bedStay = bed.get("current_stay_id") == null ? null : ((Number) bed.get("current_stay_id")).longValue();
        if (bedStay == null) {
            if (!"NORMAL".equals(String.valueOf(bed.get("service_status"))) || ((Number) bed.get("bed_status")).intValue() != 1) {
                throw new BusinessException(400, "该床位当前不可用于预约/保留（维修、待清洁或已占用）");
            }
            jdbc.update("UPDATE bed SET hold_expire_date = ? WHERE id = ?", end, bedId);
        } else if (bedStay.equals(stayId)) {
            // 在住老人保留床位：床仍归该周期所有，但标记为保留/外出，不可分配给其他人
            jdbc.update("UPDATE bed SET bed_status = 3 WHERE id = ? AND current_stay_id = ?", bedId, stayId);
        } else {
            throw new BusinessException(400, "该床位已被其他住户占用");
        }
        UserContext.LoginUser user = UserContext.require();
        jdbc.update("INSERT INTO bed_hold(customer_id, bed_id, hold_type, start_date, end_date, fee, status, remark, stay_id, created_by) VALUES(?,?,?,?,?,?, '生效中', ?, ?, ?)",
                customerId, bedId, type, start, end, fee, text(body.get("remark")), stayId, userId);
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        bedOpsService.notifyFamily(customerId, "床位保留", type + "通知",
                "老人【" + customer.get("customer_name") + "】的" + type + "已登记，保留至 " + end + "，费用 ¥" + fee + "。");
        return listHolds(null).stream().filter(h -> Integer.valueOf(id).equals(h.get("id"))).findFirst().orElse(null);
    }

    @Transactional
    public Map<String, Object> releaseHold(Integer id, Map<String, Object> body) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM bed_hold WHERE id = ?", id);
        if (rows.isEmpty()) throw new BusinessException(404, "保留床位记录不存在");
        Map<String, Object> hold = rows.get(0);
        int affected = jdbc.update("UPDATE bed_hold SET status = '已释放', released_by = ?, remark = COALESCE(?, remark) WHERE id = ? AND status IN ('生效中','已到期')",
                UserContext.require().getNickname(), text(body.get("remark")), id);
        if (affected == 0) throw new BusinessException(400, "保留床位记录不存在或已释放");
        Integer bedId = hold.get("bed_id") == null ? null : ((Number) hold.get("bed_id")).intValue();
        Long stayId = hold.get("stay_id") == null ? null : ((Number) hold.get("stay_id")).longValue();
        if (bedId != null) {
            List<Map<String, Object>> beds = jdbc.queryForList("SELECT id, bed_status, current_stay_id, hold_expire_date FROM bed WHERE id = ?", bedId);
            if (!beds.isEmpty()) {
                Map<String, Object> bed = beds.get(0);
                Long cur = bed.get("current_stay_id") == null ? null : ((Number) bed.get("current_stay_id")).longValue();
                if (cur == null && bed.get("hold_expire_date") != null) {
                    jdbc.update("UPDATE bed SET hold_expire_date = NULL WHERE id = ?", bedId);
                } else if (cur != null && stayId != null && cur.equals(stayId) && ((Number) bed.get("bed_status")).intValue() == 3) {
                    // 保留结束：老人仍在住则床位恢复“有人”（由实际回院/续住决定）
                    jdbc.update("UPDATE bed SET bed_status = 2 WHERE id = ? AND current_stay_id = ?", bedId, stayId);
                }
            }
        }
        return listHolds(null).stream().filter(h -> Integer.valueOf(id).equals(h.get("id"))).findFirst().orElse(null);
    }

    // ===================== helpers =====================

    private boolean isTrue(Object v) {
        return "1".equals(String.valueOf(v)) || "true".equalsIgnoreCase(String.valueOf(v)) || Boolean.TRUE.equals(v);
    }

    private String text(Object v) { return v == null ? null : String.valueOf(v).trim(); }

    private Integer toInt(Object v) {
        if (v == null || String.valueOf(v).isBlank()) return null;
        if (v instanceof Number n) return n.intValue();
        try { return Integer.parseInt(String.valueOf(v).trim()); } catch (NumberFormatException e) { throw new BusinessException(400, "参数格式不正确"); }
    }

    private BigDecimal parseDecimal(Object v) {
        if (v == null || String.valueOf(v).isBlank()) return BigDecimal.ZERO;
        try { return new BigDecimal(String.valueOf(v).trim()); } catch (Exception e) { throw new BusinessException(400, "金额格式不正确"); }
    }

    private LocalDate parseDate(Object v) {
        if (v == null || String.valueOf(v).isBlank()) return null;
        try { return LocalDate.parse(String.valueOf(v).trim().substring(0, 10)); } catch (Exception e) { throw new BusinessException(400, "日期格式不正确"); }
    }
}
