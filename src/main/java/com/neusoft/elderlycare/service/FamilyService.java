package com.neusoft.elderlycare.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.neusoft.elderlycare.common.BusinessException;
import com.neusoft.elderlycare.common.RowUtil;
import com.neusoft.elderlycare.dto.RenewRequest;
import com.neusoft.elderlycare.entity.Customer;
import com.neusoft.elderlycare.entity.CustomerNurseItem;
import com.neusoft.elderlycare.entity.NurseContent;
import com.neusoft.elderlycare.mapper.CustomerNurseItemMapper;
import com.neusoft.elderlycare.mapper.NurseContentMapper;
import com.neusoft.elderlycare.util.UserContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 家属端（H5）业务：绑定老人、查看照护信息、账单支付、在线续费、服务意向与评价/呼叫
 */
@Service
public class FamilyService {

    private final JdbcTemplate jdbc;
    private final CustomerService customerService;
    private final NurseService nurseService;
    private final CustomerNurseItemMapper customerNurseItemMapper;
    private final NurseContentMapper nurseContentMapper;
    private final LedgerService ledger;
    private final PaymentGateway paymentGateway;

    public FamilyService(JdbcTemplate jdbc, CustomerService customerService, NurseService nurseService,
                         CustomerNurseItemMapper customerNurseItemMapper, NurseContentMapper nurseContentMapper,
                         LedgerService ledger, PaymentGateway paymentGateway) {
        this.jdbc = jdbc;
        this.customerService = customerService;
        this.nurseService = nurseService;
        this.customerNurseItemMapper = customerNurseItemMapper;
        this.nurseContentMapper = nurseContentMapper;
        this.ledger = ledger;
        this.paymentGateway = paymentGateway;
    }

    private void ensureNotElder() {
        UserContext.LoginUser user = UserContext.require();
        if (Integer.valueOf(13).equals(user.getRoleId())) {
            throw new BusinessException(403, "长者自助账号仅支持查看信息、一键呼叫和评价，该操作请由家属办理");
        }
    }

    /** 门户功能位校验（角色 3 家属/监护人、角色 13 老人本人；功能位由管理员在用户管理中配置，默认家属全量、老人仅 view/call/evaluate） */
    private void ensurePortalFlag(Integer userId, String flag) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT role_id, portal_flags FROM `user` WHERE id = ?", userId);
        if (rows.isEmpty()) throw new BusinessException(401, "账号不存在");
        int roleId = ((Number) rows.get(0).get("role_id")).intValue();
        if (roleId != 3 && roleId != 13) throw new BusinessException(403, "仅家属/老人门户账号可使用该功能");
        String flags = rows.get(0).get("portal_flags") == null ? null : String.valueOf(rows.get(0).get("portal_flags"));
        if (flags == null || flags.isBlank()) flags = com.neusoft.elderlycare.service.UserService.defaultFlags(roleId);
        if (!List.of(flags.split(",")).contains(flag)) {
            throw new BusinessException(403, "当前门户账号未开通该功能（" + flag + "），请联系管理员在用户管理中调整门户功能位");
        }
    }

    public List<Map<String, Object>> boundCustomers(Integer userId) {
        List<Map<String, Object>> links = RowUtil.normalize(jdbc.queryForList(
                "SELECT fc.customer_id AS customerId, fc.relation AS relation, c.customer_name AS customerName " +
                        "FROM family_customer fc JOIN customer c ON c.id = fc.customer_id " +
                        "WHERE fc.user_id = ? AND c.is_deleted = 0 ORDER BY fc.is_default DESC, fc.id ASC", userId));
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> link : links) {
            Integer customerId = ((Number) link.get("customerId")).intValue();
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("relation", link.get("relation"));
            item.put("customer", customerService.getCustomerDetail(customerId));
            result.add(item);
        }
        return result;
    }

    private Integer resolveCustomerId(Integer userId, Integer customerId) {
        if (customerId != null) {
            Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM family_customer WHERE user_id = ? AND customer_id = ?",
                    Integer.class, userId, customerId);
            if (count == null || count == 0) {
                throw new BusinessException(403, "该老人未绑定到当前账号，无法查看");
            }
            return customerId;
        }
        List<Integer> ids = jdbc.queryForList("SELECT customer_id FROM family_customer WHERE user_id = ? ORDER BY is_default DESC, id ASC LIMIT 1",
                Integer.class, userId);
        if (ids.isEmpty()) {
            throw new BusinessException(404, "当前账号尚未绑定老人，请联系管理员");
        }
        return ids.get(0);
    }

    public Map<String, Object> overview(Integer userId, Integer customerId) {
        Integer cid = resolveCustomerId(userId, customerId);
        Customer customer = customerService.getCustomerDetail(cid);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("customer", customer);
        result.put("items", nurseService.getCustomerNurseItems(cid));
        result.put("records", nurseService.listNurseRecords(null, cid));
        result.put("outwards", RowUtil.normalize(jdbc.queryForList(
                "SELECT id, outgoingreason AS outgoingReason, outgoingtime AS outgoingTime, expectedreturntime AS expectedReturnTime, " +
                        "actualreturntime AS actualReturnTime, auditstatus AS auditStatus, auditperson AS auditPerson, audittime AS auditTime " +
                        "FROM outward WHERE customer_id = ? AND is_deleted = 0 ORDER BY id DESC LIMIT 5", cid)));
        result.put("backdowns", RowUtil.normalize(jdbc.queryForList(
                "SELECT id, retreattime AS retreatTime, retreattype AS retreatType, retreatreason AS retreatReason, " +
                        "auditstatus AS auditStatus, auditperson AS auditPerson, audittime AS auditTime " +
                        "FROM backdown WHERE customer_id = ? AND is_deleted = 0 ORDER BY id DESC LIMIT 5", cid)));
        result.put("bills", bills(userId, cid));
        result.put("requests", RowUtil.normalize(jdbc.queryForList(
                "SELECT id, customer_id AS customerId, request_type AS requestType, content, expect_time AS expectTime, " +
                        "status, handle_remark AS handleRemark, handler, handle_time AS handleTime, create_time AS createTime " +
                        "FROM family_request WHERE user_id = ? AND customer_id = ? ORDER BY id DESC LIMIT 10", userId, cid)));
        result.put("tickets", RowUtil.normalize(jdbc.queryForList(
                "SELECT id, customer_id AS customerId, type, title, content, priority, status, handler, handle_result AS handleResult, " +
                        "create_time AS createTime, handle_time AS handleTime FROM service_ticket WHERE create_by = ? ORDER BY id DESC LIMIT 10", userId)));
        result.put("notifications", RowUtil.normalize(jdbc.queryForList(
                "SELECT id, customer_id AS customerId, notify_type AS notifyType, title, content, is_read AS isRead, read_at AS readAt, create_time AS createTime " +
                        "FROM notification_record WHERE customer_id = ? AND (user_id = ? OR user_id IS NULL) ORDER BY id DESC LIMIT 30", cid, userId)));
        return result;
    }

    public List<Map<String, Object>> bills(Integer userId, Integer customerId) {
        Integer cid = resolveCustomerId(userId, customerId);
        List<Map<String, Object>> bills = RowUtil.normalize(jdbc.queryForList(
                "SELECT id, customer_id AS customerId, bill_type AS billType, amount, paid_amount AS paidAmount, status, period, " +
                        "due_date AS dueDate, invoice_no AS invoiceNo, remark, create_time AS createTime, update_time AS updateTime " +
                        "FROM finance_bill WHERE customer_id = ? AND is_deleted = 0 ORDER BY id DESC", cid));
        for (Map<String, Object> bill : bills) {
            Integer billId = ((Number) bill.get("id")).intValue();
            bill.put("payments", RowUtil.normalize(jdbc.queryForList(
                    "SELECT id, amount, pay_method AS payMethod, pay_time AS payTime, operator_name AS operatorName, remark " +
                            "FROM finance_payment WHERE bill_id = ? ORDER BY id DESC", billId)));
        }
        return bills;
    }

    @Transactional
    public Map<String, Object> payBill(Integer userId, Integer billId) {
        ensurePortalFlag(userId, "pay");
        if (billId == null) {
            throw new BusinessException(400, "账单ID不能为空");
        }
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM finance_bill WHERE id = ? AND is_deleted = 0", billId);
        if (rows.isEmpty()) {
            throw new BusinessException(404, "账单不存在");
        }
        Map<String, Object> bill = rows.get(0);
        Integer customerId = ((Number) bill.get("customer_id")).intValue();
        resolveCustomerId(userId, customerId);
        String status = String.valueOf(bill.get("status"));
        if ("已支付".equals(status)) {
            throw new BusinessException(400, "该账单已支付，无需重复支付");
        }
        if ("已取消".equals(status) || "已退款".equals(status)) {
            throw new BusinessException(400, "该账单当前状态不可支付");
        }
        BigDecimal remaining = ledger.nz(RowUtil.decimal(bill.get("amount"))).subtract(ledger.paidOnBill(billId));
        if (remaining.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(400, "该账单无需支付");
        }
        UserContext.LoginUser user = UserContext.require();
        Long stayId = bill.get("stay_id") == null ? null : ((Number) bill.get("stay_id")).longValue();
        // 统一走支付网关抽象（当前为 Mock），生成第三方交易号后写资金流水；重复请求按交易号幂等
        PaymentGateway.PayResult result = paymentGateway.pay("BILL", stayId, billId.longValue(), remaining, null);
        if (!result.success()) throw new BusinessException(400, "支付未成功：" + result.message());
        ledger.payBill(billId, remaining, "在线支付(" + result.channel() + ")", "FAMILY_ONLINE", result.refNo(),
                user.getNickname(), user.getId(), "家属端在线支付账单（模拟支付渠道）");
        return RowUtil.normalizeOne(jdbc.queryForMap(
                "SELECT id, customer_id AS customerId, bill_type AS billType, amount, paid_amount AS paidAmount, status, period, due_date AS dueDate, " +
                        "invoice_no AS invoiceNo, remark, create_time AS createTime, update_time AS updateTime FROM finance_bill WHERE id = ?", billId));
    }

    @Transactional
    public Map<String, Object> renewItem(Integer userId, Integer customerNurseItemId, RenewRequest req) {
        ensurePortalFlag(userId, "renew");
        CustomerNurseItem item = customerNurseItemMapper.selectById(customerNurseItemId);
        if (item == null || (item.getIsDeleted() != null && item.getIsDeleted() != 0)) {
            throw new BusinessException(404, "护理项目不存在或已移除");
        }
        resolveCustomerId(userId, item.getCustomerId());
        if (req == null || req.getAddNumber() == null || req.getAddNumber() <= 0) {
            throw new BusinessException(400, "续费数量必须大于0");
        }
        if (req.getMaturityTime() == null) {
            throw new BusinessException(400, "请选择服务到期时间");
        }
        CustomerNurseItem renewed = nurseService.renewCustomerNurseItem(customerNurseItemId, req);
        Map<String, Object> snap = jdbc.queryForMap("SELECT stay_id, unit_price_snapshot, item_name_snapshot, custormer_id FROM customernurseitem WHERE id = ?", customerNurseItemId);
        String itemName = snap.get("item_name_snapshot") == null ? "护理项目" : String.valueOf(snap.get("item_name_snapshot"));
        BigDecimal unitPrice = parsePrice(snap.get("unit_price_snapshot") == null ? null : String.valueOf(snap.get("unit_price_snapshot")));
        BigDecimal amount = unitPrice.multiply(BigDecimal.valueOf(req.getAddNumber()));
        Long stayId = snap.get("stay_id") == null ? null : ((Number) snap.get("stay_id")).longValue();
        Integer customerId = ((Number) snap.get("custormer_id")).intValue();
        LocalDate today = LocalDate.now();
        String period = today.getYear() + "-" + String.format("%02d", today.getMonthValue());
        UserContext.LoginUser user = UserContext.require();
        PaymentGateway.PayResult pay = paymentGateway.pay("RENEW", stayId, null, amount, "RENEW-" + customerNurseItemId + "-" + System.currentTimeMillis());
        jdbc.update("INSERT INTO finance_bill(customer_id, bill_type, amount, paid_amount, status, period, due_date, remark, create_time, update_time, stay_id, source) VALUES(?,?,?,?,'已支付',?,?,?,NOW(),NOW(),?,?)",
                customerId, "护理续费", amount, amount, period, today,
                "家属在线续费：" + itemName + " × " + req.getAddNumber(), stayId, "FAMILY_RENEW");
        Integer billId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        jdbc.update("INSERT INTO finance_bill_item(bill_id, fee_type, description, quantity, unit_price, amount) VALUES(?,?,?,?,?,?)",
                billId, "护理续费", itemName + " ×" + req.getAddNumber(), BigDecimal.valueOf(req.getAddNumber()), unitPrice, amount);
        if (amount.compareTo(BigDecimal.ZERO) > 0) {
            ledger.record("BILL_PAYMENT", amount, customerId, stayId, billId.longValue(), "在线支付(" + pay.channel() + ")", "FAMILY_ONLINE",
                    pay.refNo(), "在线续费自动支付（模拟支付渠道）", user.getNickname(), user.getId(), java.time.LocalDateTime.now());
            ledger.recomputeBill(billId);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("item", renewed);
        result.put("billId", billId);
        result.put("amount", amount);
        result.put("payChannel", pay.channel());
        return result;
    }

    private BigDecimal parsePrice(String servicePrice) {
        if (!StringUtils.hasText(servicePrice) || servicePrice.contains("免费")) {
            return BigDecimal.ZERO;
        }
        Matcher matcher = Pattern.compile("(\\d+(?:\\.\\d+)?)").matcher(servicePrice);
        return matcher.find() ? new BigDecimal(matcher.group(1)) : BigDecimal.ZERO;
    }

    public List<Map<String, Object>> listRequests(Integer userId, Integer customerId) {
        if (customerId != null) {
            resolveCustomerId(userId, customerId);
            return RowUtil.normalize(jdbc.queryForList(
                    "SELECT id, customer_id AS customerId, request_type AS requestType, content, expect_time AS expectTime, status, " +
                            "handle_remark AS handleRemark, handler, handle_time AS handleTime, create_time AS createTime " +
                            "FROM family_request WHERE user_id = ? AND customer_id = ? ORDER BY id DESC", userId, customerId));
        }
        return RowUtil.normalize(jdbc.queryForList(
                "SELECT id, customer_id AS customerId, request_type AS requestType, content, expect_time AS expectTime, status, " +
                        "handle_remark AS handleRemark, handler, handle_time AS handleTime, create_time AS createTime " +
                        "FROM family_request WHERE user_id = ? ORDER BY id DESC", userId));
    }

    public Map<String, Object> submitRequest(Integer userId, Map<String, Object> body) {
        ensurePortalFlag(userId, "request");
        Integer customerId = toInt(body.get("customerId"));
        resolveCustomerId(userId, customerId);
        String type = toStr(body.get("requestType"));
        List<String> allowed = List.of("VISIT", "OUTWARD", "BACKDOWN", "RENEW");
        if (!StringUtils.hasText(type) || !allowed.contains(type)) {
            throw new BusinessException(400, "请选择正确的申请意向类型");
        }
        String content = toStr(body.get("content"));
        if (!StringUtils.hasText(content)) {
            throw new BusinessException(400, "请填写申请说明");
        }
        LocalDate expectTime = parseDate(body.get("expectTime"));
        jdbc.update("INSERT INTO family_request(user_id, customer_id, request_type, content, expect_time, status) VALUES(?,?,?,?,?,'待处理')",
                userId, customerId, type, content, expectTime);
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        return RowUtil.normalizeOne(jdbc.queryForMap(
                "SELECT id, customer_id AS customerId, request_type AS requestType, content, expect_time AS expectTime, status, create_time AS createTime " +
                        "FROM family_request WHERE id = ?", id));
    }

    public Map<String, Object> submitTicket(Integer userId, Map<String, Object> body) {
        Integer customerId = toInt(body.get("customerId"));
        resolveCustomerId(userId, customerId);
        String reqType = toStr(body.get("type"));
        // 呼叫/评价走 call/evaluate 功能位，其余服务单（投诉/建议/工单）走 ticket 功能位
        ensurePortalFlag(userId, "呼叫".equals(reqType) ? "call" : ("评价".equals(reqType) ? "evaluate" : "ticket"));
        String type = reqType;
        if (!StringUtils.hasText(type)) {
            type = "建议";
        }
        if (!List.of("投诉", "建议", "评价", "呼叫", "工单").contains(type)) {
            throw new BusinessException(400, "不支持的服务类型");
        }
        String title = toStr(body.get("title"));
        if (!StringUtils.hasText(title)) {
            title = type + "信息";
        }
        String content = toStr(body.get("content"));
        String priority = toStr(body.get("priority"));
        if (!StringUtils.hasText(priority)) {
            priority = "呼叫".equals(type) ? "紧急" : "普通";
        }
        UserContext.LoginUser user = UserContext.require();
        jdbc.update("INSERT INTO service_ticket(customer_id, type, title, content, priority, status, source, create_by) VALUES(?,?,?,?,?,?,?,?)",
                customerId, type, title.trim(), content, priority, "待处理", "家属端", user.getId());
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        return RowUtil.normalizeOne(jdbc.queryForMap(
                "SELECT id, customer_id AS customerId, type, title, content, priority, status, source, create_time AS createTime FROM service_ticket WHERE id = ?", id));
    }

    public List<Map<String, Object>> listTickets(Integer userId) {
        return RowUtil.normalize(jdbc.queryForList(
                "SELECT id, customer_id AS customerId, type, title, content, priority, status, handler, handle_result AS handleResult, " +
                        "create_time AS createTime, handle_time AS handleTime FROM service_ticket WHERE create_by = ? ORDER BY id DESC", userId));
    }

    /** 标记通知已读：只能操作本人（或未指定接收人且属于已绑定老人）的通知 */
    public void markNotificationRead(Integer userId, Integer notificationId) {
        if (notificationId == null) throw new BusinessException(400, "通知ID不能为空");
        int affected = jdbc.update("UPDATE notification_record SET is_read = 1, read_at = NOW() WHERE id = ? "
                + "AND (user_id = ? OR (user_id IS NULL AND customer_id IN (SELECT customer_id FROM family_customer WHERE user_id = ?)))",
                notificationId, userId, userId);
        if (affected == 0) throw new BusinessException(404, "通知不存在或不属于当前账号");
    }

    public void markAllNotificationsRead(Integer userId, Integer customerId) {
        Integer cid = resolveCustomerId(userId, customerId);
        jdbc.update("UPDATE notification_record SET is_read = 1, read_at = NOW() WHERE customer_id = ? AND (user_id = ? OR user_id IS NULL) AND is_read = 0", cid, userId);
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

    private String toStr(Object v) {
        return v == null ? null : String.valueOf(v).trim();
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
