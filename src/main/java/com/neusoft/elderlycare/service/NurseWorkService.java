package com.neusoft.elderlycare.service;

import com.neusoft.elderlycare.common.BusinessException;
import com.neusoft.elderlycare.common.RowUtil;
import com.neusoft.elderlycare.dto.PurchaseItem;
import com.neusoft.elderlycare.dto.PurchaseRequest;
import com.neusoft.elderlycare.entity.Customer;
import com.neusoft.elderlycare.entity.CustomerNurseItem;
import com.neusoft.elderlycare.entity.NurseContent;
import com.neusoft.elderlycare.mapper.CustomerNurseItemMapper;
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
 * 护士/护士长工作台：按数据范围（全机构/楼层）查看护理情况、调整护理计划、审核护理记录、异常事件与提醒
 */
@Service
public class NurseWorkService {

    private final JdbcTemplate jdbc;
    private final CustomerService customerService;
    private final NurseService nurseService;
    private final CustomerNurseItemMapper customerNurseItemMapper;
    private final CareExecutionService careExecutionService;
    private final StayService stayService;

    public NurseWorkService(JdbcTemplate jdbc, CustomerService customerService, NurseService nurseService,
                            CustomerNurseItemMapper customerNurseItemMapper, CareExecutionService careExecutionService,
                            StayService stayService) {
        this.jdbc = jdbc;
        this.customerService = customerService;
        this.nurseService = nurseService;
        this.customerNurseItemMapper = customerNurseItemMapper;
        this.careExecutionService = careExecutionService;
        this.stayService = stayService;
    }

    private String[] scopeInfo(Integer userId) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT scope_type AS scopeType, scope_value AS scopeValue FROM `user` WHERE id = ?", userId);
        if (rows.isEmpty()) {
            return new String[]{"ALL", null};
        }
        Object type = rows.get(0).get("scopeType");
        Object value = rows.get(0).get("scopeValue");
        return new String[]{type == null ? "ALL" : String.valueOf(type), value == null ? null : String.valueOf(value)};
    }

    private List<Integer> scopedRoomNos(Integer userId) {
        String[] scope = scopeInfo(userId);
        if (!"FLOOR".equalsIgnoreCase(scope[0])) {
            return null;
        }
        return jdbc.queryForList("SELECT room_no FROM room WHERE room_floor = ? ORDER BY room_no", Integer.class, scope[1]);
    }

    private String scopeClause(Integer userId, List<Object> args, String alias) {
        List<Integer> rooms = scopedRoomNos(userId);
        if (rooms == null) {
            return "";
        }
        if (rooms.isEmpty()) {
            return " AND 1 = 0 ";
        }
        StringBuilder sb = new StringBuilder(" AND ").append(alias).append(".room_no IN (");
        for (int i = 0; i < rooms.size(); i++) {
            sb.append(i == 0 ? "?" : ",?");
            args.add(rooms.get(i));
        }
        sb.append(") ");
        return sb.toString();
    }

    private void verifyCustomerScope(Integer userId, Integer customerId) {
        Customer customer = customerService.getActiveCustomer(customerId);
        List<Integer> rooms = scopedRoomNos(userId);
        if (rooms != null) {
            try {
                int roomNo = Integer.parseInt(customer.getRoomNo());
                if (!rooms.contains(roomNo)) {
                    throw new BusinessException(403, "该客户不在您负责的楼层范围内");
                }
            } catch (NumberFormatException e) {
                throw new BusinessException(403, "该客户不在您负责的楼层范围内");
            }
        }
    }

    public List<Customer> listCustomers(Integer userId, String name) {
        List<Customer> all = customerService.listCustomers(name, null);
        List<Integer> rooms = scopedRoomNos(userId);
        if (rooms == null) {
            return all;
        }
        List<Customer> result = new ArrayList<>();
        for (Customer c : all) {
            try {
                if (rooms.contains(Integer.parseInt(c.getRoomNo()))) {
                    result.add(c);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return result;
    }

    private List<Map<String, Object>> queryRecords(Integer userId, Integer customerId, String customerName, Integer auditStatus) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT nr.id, nr.customer_id AS customerId, c.customer_name AS customerName, nr.item_id AS itemId, nc.nursing_name AS itemName, " +
                        "nr.nursing_time AS nursingTime, nr.nursing_content AS nursingContent, nr.nursing_count AS nursingCount, nr.user_id AS userId, " +
                        "u.nickname AS userName, nr.audit_status AS auditStatus, nr.audit_by AS auditBy, nr.audit_time AS auditTime, nr.audit_remark AS auditRemark " +
                        "FROM nurserecord nr JOIN customer c ON c.id = nr.customer_id LEFT JOIN nursecontent nc ON nc.id = nr.item_id " +
                        "LEFT JOIN `user` u ON u.id = nr.user_id WHERE nr.is_deleted = 0 ");
        if (customerId != null) {
            sql.append(" AND nr.customer_id = ? ");
            args.add(customerId);
        }
        if (StringUtils.hasText(customerName)) {
            sql.append(" AND c.customer_name LIKE ? ");
            args.add("%" + customerName.trim() + "%");
        }
        if (auditStatus != null) {
            sql.append(" AND COALESCE(nr.audit_status, 0) = ? ");
            args.add(auditStatus);
        }
        sql.append(scopeClause(userId, args, "c"));
        sql.append(" ORDER BY nr.nursing_time DESC, nr.id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> getCare(Integer userId, Integer customerId) {
        verifyCustomerScope(userId, customerId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("customer", customerService.getCustomerDetail(customerId));
        result.put("items", nurseService.getCustomerNurseItems(customerId));
        result.put("records", queryRecords(userId, customerId, null, null));
        return result;
    }

    public List<NurseContent> availableItems(Integer userId, Integer customerId, String name) {
        verifyCustomerScope(userId, customerId);
        return nurseService.getAvailableItemsForCustomer(customerId, name);
    }

    public List<CustomerNurseItem> addCareItem(Integer userId, Integer customerId, Map<String, Object> body) {
        verifyCustomerScope(userId, customerId);
        Integer itemId = toInt(body.get("itemId"));
        if (itemId == null) {
            throw new BusinessException(400, "请选择要添加的护理项目");
        }
        PurchaseItem pi = new PurchaseItem();
        pi.setItemId(itemId);
        pi.setNurseNumber(toInt(body.get("nurseNumber")) == null ? 1 : toInt(body.get("nurseNumber")));
        pi.setBuyTime(LocalDate.now());
        LocalDate maturity = parseDate(body.get("maturityTime"));
        pi.setMaturityTime(maturity == null ? LocalDate.now().plusMonths(3) : maturity);
        PurchaseRequest request = new PurchaseRequest();
        request.setItems(List.of(pi));
        return nurseService.purchaseItems(customerId, request);
    }

    public void removeCareItem(Integer userId, Integer customerId, Integer recordId) {
        verifyCustomerScope(userId, customerId);
        CustomerNurseItem item = customerNurseItemMapper.selectById(recordId);
        if (item == null || (item.getIsDeleted() != null && item.getIsDeleted() != 0) || !customerId.equals(item.getCustomerId())) {
            throw new BusinessException(404, "该客户的护理项目不存在或已移除");
        }
        nurseService.removeCustomerNurseItem(recordId);
    }

    public List<Map<String, Object>> listRecords(Integer userId, String customerName, Integer auditStatus) {
        return queryRecords(userId, null, customerName, auditStatus);
    }

    public Map<String, Object> auditRecord(Integer userId, Integer recordId, Map<String, Object> body) {
        Integer auditStatus = toInt(body.get("auditStatus"));
        if (auditStatus == null || (auditStatus != 1 && auditStatus != 2)) {
            throw new BusinessException(400, "审核结果只能为通过(1)或退回(2)");
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT nr.id, c.room_no AS roomNo FROM nurserecord nr JOIN customer c ON c.id = nr.customer_id WHERE nr.id = ? AND nr.is_deleted = 0", recordId);
        if (rows.isEmpty()) {
            throw new BusinessException(404, "护理记录不存在或已移除");
        }
        List<Integer> rooms = scopedRoomNos(userId);
        if (rooms != null && !rooms.contains(parseInt(rows.get(0).get("roomNo")))) {
            throw new BusinessException(403, "该护理记录不在您负责的楼层范围内");
        }
        UserContext.LoginUser user = UserContext.require();
        String remark = body.get("auditRemark") == null ? null : String.valueOf(body.get("auditRemark"));
        Integer oldStatus = jdbc.queryForObject("SELECT COALESCE(audit_status, 0) FROM nurserecord WHERE id = ?", Integer.class, recordId);
        if (oldStatus != null && oldStatus == 1) throw new BusinessException(400, "该护理记录已审核通过，不能重复审核");
        if (auditStatus == 2) {
            // 审核退回 = 作废记录并返还已扣次数，保留退回原因
            careExecutionService.voidRecord(recordId, remark == null || remark.isBlank() ? "护士审核退回" : remark, user.getNickname(), userId);
            java.util.Map<String, Object> result = new java.util.LinkedHashMap<>();
            result.put("id", recordId);
            result.put("auditStatus", 2);
            result.put("auditBy", user.getNickname());
            result.put("auditRemark", remark);
            result.put("voided", true);
            return result;
        }
        jdbc.update("UPDATE nurserecord SET audit_status = 1, audit_by = ?, audit_time = NOW(), audit_remark = ? WHERE id = ?",
                user.getNickname(), remark, recordId);
        return queryRecords(userId, null, null, null).stream()
                .filter(r -> Integer.valueOf(recordId).equals(r.get("id")))
                .findFirst().orElse(null);
    }

    public List<Map<String, Object>> listEvents(Integer userId, String status) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT ne.id, ne.customer_id AS customerId, c.customer_name AS customerName, c.room_no AS roomNo, ne.event_type AS eventType, " +
                        "ne.severity, ne.description, ne.status, ne.handler_id AS handlerId, hu.nickname AS handlerName, ne.handle_result AS handleResult, " +
                        "ne.create_time AS createTime, ne.handle_time AS handleTime, cu.nickname AS creatorName, ne.audit_by AS auditBy, ne.audit_time AS auditTime " +
                        "FROM nurse_event ne JOIN customer c ON c.id = ne.customer_id LEFT JOIN `user` hu ON hu.id = ne.handler_id " +
                        "LEFT JOIN `user` cu ON cu.id = ne.create_by WHERE ne.is_deleted = 0 ");
        if (StringUtils.hasText(status)) {
            sql.append(" AND ne.status = ? ");
            args.add(status.trim());
        }
        sql.append(scopeClause(userId, args, "c"));
        sql.append(" ORDER BY ne.id DESC");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> createEvent(Integer userId, Map<String, Object> body) {
        Integer customerId = toInt(body.get("customerId"));
        if (customerId == null) {
            throw new BusinessException(400, "请选择客户");
        }
        verifyCustomerScope(userId, customerId);
        String eventType = body.get("eventType") == null ? null : String.valueOf(body.get("eventType")).trim();
        String description = body.get("description") == null ? null : String.valueOf(body.get("description")).trim();
        if (!StringUtils.hasText(eventType) || !StringUtils.hasText(description)) {
            throw new BusinessException(400, "请填写事件类型和事件描述");
        }
        String severity = body.get("severity") == null ? "一般" : String.valueOf(body.get("severity"));
        jdbc.update("INSERT INTO nurse_event(customer_id, event_type, severity, description, status, create_by) VALUES(?,?,?,?, '待处理', ?)",
                customerId, eventType, severity, description, userId);
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        return listEvents(userId, null).stream().filter(e -> Integer.valueOf(id).equals(e.get("id"))).findFirst().orElse(null);
    }

    public Map<String, Object> handleEvent(Integer userId, Integer eventId, Map<String, Object> body) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT ne.id, ne.status, c.room_no AS roomNo FROM nurse_event ne JOIN customer c ON c.id = ne.customer_id WHERE ne.id = ? AND ne.is_deleted = 0", eventId);
        if (rows.isEmpty()) {
            throw new BusinessException(404, "异常事件不存在");
        }
        List<Integer> rooms = scopedRoomNos(userId);
        if (rooms != null && !rooms.contains(parseInt(rows.get(0).get("roomNo")))) {
            throw new BusinessException(403, "该异常事件不在您负责的楼层范围内");
        }
        String status = body.get("status") == null ? "已处理" : String.valueOf(body.get("status"));
        if (!List.of("处理中", "已处理", "已关闭").contains(status)) {
            throw new BusinessException(400, "不支持的处置状态");
        }
        String result = body.get("handleResult") == null ? null : String.valueOf(body.get("handleResult"));
        if ("已处理".equals(status) && !StringUtils.hasText(result)) {
            throw new BusinessException(400, "请填写处理结果");
        }
        jdbc.update("UPDATE nurse_event SET status = ?, handler_id = ?, handle_result = ?, handle_time = NOW() WHERE id = ?",
                status, userId, result, eventId);
        return listEvents(userId, null).stream().filter(e -> Integer.valueOf(eventId).equals(e.get("id"))).findFirst().orElse(null);
    }

    public Map<String, Object> reminders(Integer userId) {
        List<Object> args1 = new ArrayList<>();
        String contractSql = "SELECT c.id AS customerId, c.customer_name AS customerName, c.room_no AS roomNo, b.bed_no AS bedNo, " +
                "c.expiration_date AS expirationDate, DATEDIFF(c.expiration_date, CURDATE()) AS daysLeft " +
                "FROM customer c JOIN stay st ON st.customer_id = c.id AND st.status IN ('IN_RESIDENCE','OUT','HOSPITAL') " +
                "LEFT JOIN bed b ON b.id = c.bed_id WHERE c.is_deleted = 0 " +
                "AND c.expiration_date BETWEEN CURDATE() AND DATE_ADD(CURDATE(), INTERVAL 60 DAY) ";
        contractSql += scopeClause(userId, args1, "c") + " ORDER BY c.expiration_date ASC";
        List<Map<String, Object>> expiringContracts = RowUtil.normalize(jdbc.queryForList(contractSql, args1.toArray()));

        List<Object> args2 = new ArrayList<>();
        String itemsSql = "SELECT cni.id, cni.custormer_id AS customerId, c.customer_name AS customerName, nc.nursing_name AS itemName, " +
                "cni.maturity_time AS maturityTime, cni.nurse_number AS nurseNumber, " +
                "CASE WHEN cni.maturity_time < CURDATE() THEN 1 ELSE 0 END AS expired, " +
                "CASE WHEN cni.nurse_number <= 0 THEN 1 ELSE 0 END AS arrears " +
                "FROM customernurseitem cni JOIN customer c ON c.id = cni.custormer_id JOIN stay st ON st.customer_id = c.id AND st.status IN ('IN_RESIDENCE','OUT','HOSPITAL') " +
                "LEFT JOIN nursecontent nc ON nc.id = cni.item_id " +
                "WHERE (cni.is_deleted IS NULL OR cni.is_deleted = 0) AND c.is_deleted = 0 " +
                "AND (cni.maturity_time < CURDATE() OR cni.nurse_number <= 0) ";
        itemsSql += scopeClause(userId, args2, "c") + " ORDER BY cni.maturity_time ASC, cni.id ASC";
        List<Map<String, Object>> abnormalItems = RowUtil.normalize(jdbc.queryForList(itemsSql, args2.toArray()));

        List<Object> args3 = new ArrayList<>();
        String eventSql = "SELECT ne.id, c.customer_name AS customerName, ne.event_type AS eventType, ne.severity, ne.description, ne.status, ne.create_time AS createTime " +
                "FROM nurse_event ne JOIN customer c ON c.id = ne.customer_id JOIN stay st ON st.customer_id = c.id AND st.status IN ('IN_RESIDENCE','OUT','HOSPITAL') " +
                "WHERE ne.is_deleted = 0 AND ne.status <> '已关闭' ";
        eventSql += scopeClause(userId, args3, "c") + " ORDER BY ne.id DESC";
        List<Map<String, Object>> pendingEvents = RowUtil.normalize(jdbc.queryForList(eventSql, args3.toArray()));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("expiringContracts", expiringContracts);
        result.put("abnormalItems", abnormalItems);
        result.put("pendingEvents", pendingEvents);
        return result;
    }

    private int parseInt(Object value) {
        if (value instanceof Number n) {
            return n.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (Exception e) {
            return -1;
        }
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

    private LocalDate parseDate(Object v) {
        if (v == null || String.valueOf(v).isBlank()) return null;
        try {
            return LocalDate.parse(String.valueOf(v).trim().substring(0, 10));
        } catch (Exception e) {
            throw new BusinessException(400, "日期格式不正确，应为 yyyy-MM-dd");
        }
    }
}
