package com.neusoft.elderlycare.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.neusoft.elderlycare.common.BusinessException;
import com.neusoft.elderlycare.dto.BackdownApplyRequest;
import com.neusoft.elderlycare.dto.NurseRecordRequest;
import com.neusoft.elderlycare.dto.OutwardApplyRequest;
import com.neusoft.elderlycare.entity.Backdown;
import com.neusoft.elderlycare.entity.Bed;
import com.neusoft.elderlycare.entity.Customer;
import com.neusoft.elderlycare.entity.CustomerNurseItem;
import com.neusoft.elderlycare.entity.NurseRecord;
import com.neusoft.elderlycare.entity.Outward;
import com.neusoft.elderlycare.entity.User;
import com.neusoft.elderlycare.mapper.BackdownMapper;
import com.neusoft.elderlycare.mapper.BedMapper;
import com.neusoft.elderlycare.mapper.CustomerMapper;
import com.neusoft.elderlycare.mapper.CustomerNurseItemMapper;
import com.neusoft.elderlycare.mapper.NurseRecordMapper;
import com.neusoft.elderlycare.mapper.OutwardMapper;
import com.neusoft.elderlycare.mapper.UserMapper;
import com.neusoft.elderlycare.util.UserContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 健康管家业务以及管理员对退住/外出申请的审批、健康管家服务对象绑定
 */
@Service
public class HealthService {

    private final CustomerMapper customerMapper;
    private final BedMapper bedMapper;
    private final UserMapper userMapper;
    private final CustomerNurseItemMapper customerNurseItemMapper;
    private final NurseRecordMapper nurseRecordMapper;
    private final OutwardMapper outwardMapper;
    private final BackdownMapper backdownMapper;
    private final CustomerService customerService;
    private final NurseService nurseService;
    private final BedOpsService bedOpsService;
    private final StayService stayService;
    private final BedStateService bedStateService;
    private final CareExecutionService careExecutionService;
    private final CheckoutService checkoutService;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    public HealthService(CustomerMapper customerMapper, BedMapper bedMapper, UserMapper userMapper,
                         CustomerNurseItemMapper customerNurseItemMapper, NurseRecordMapper nurseRecordMapper,
                         OutwardMapper outwardMapper, BackdownMapper backdownMapper,
                         CustomerService customerService, NurseService nurseService, BedOpsService bedOpsService,
                         StayService stayService, BedStateService bedStateService,
                         CareExecutionService careExecutionService, CheckoutService checkoutService,
                         org.springframework.jdbc.core.JdbcTemplate jdbc) {
        this.customerMapper = customerMapper;
        this.bedMapper = bedMapper;
        this.userMapper = userMapper;
        this.customerNurseItemMapper = customerNurseItemMapper;
        this.nurseRecordMapper = nurseRecordMapper;
        this.outwardMapper = outwardMapper;
        this.backdownMapper = backdownMapper;
        this.customerService = customerService;
        this.nurseService = nurseService;
        this.bedOpsService = bedOpsService;
        this.stayService = stayService;
        this.bedStateService = bedStateService;
        this.careExecutionService = careExecutionService;
        this.checkoutService = checkoutService;
        this.jdbc = jdbc;
    }

    private boolean active(Integer deleted) {
        return deleted == null || deleted == 0;
    }

    private Customer verifyOwnCustomer(Integer workerId, Integer customerId) {
        Customer customer = customerService.getActiveCustomer(customerId);
        if (!Objects.equals(customer.getUserId(), workerId)) {
            throw new BusinessException(403, "该客户不在您的服务范围内");
        }
        stayService.requireInHouse(customerId);
        return customer;
    }

    private User verifyWorker(Integer workerId) {
        if (workerId == null) {
            throw new BusinessException(400, "健康管家ID不能为空");
        }
        User worker = userMapper.selectById(workerId);
        if (worker == null || !active(worker.getIsDeleted()) || !Integer.valueOf(2).equals(worker.getRoleId())) {
            throw new BusinessException(404, "健康管家不存在");
        }
        return worker;
    }

    // ===================== 健康管家：服务客户 =====================

    public List<Customer> listOwnCustomers(Integer workerId, String name) {
        LambdaQueryWrapper<Customer> lw = new LambdaQueryWrapper<Customer>()
                .eq(Customer::getIsDeleted, 0)
                .eq(Customer::getUserId, workerId)
                .inSql(Customer::getId, "SELECT customer_id FROM stay WHERE status IN ('IN_RESIDENCE','OUT','HOSPITAL')");
        if (StringUtils.hasText(name)) {
            lw.like(Customer::getCustomerName, name.trim());
        }
        lw.orderByAsc(Customer::getId);
        List<Customer> list = customerMapper.selectList(lw);
        customerService.enrichCustomers(list);
        return list;
    }

    public List<CustomerNurseItem> getDailyCareItems(Integer workerId, Integer customerId) {
        verifyOwnCustomer(workerId, customerId);
        return nurseService.getCustomerNurseItems(customerId);
    }

    @Transactional
    public NurseRecord addNurseRecord(Integer workerId, NurseRecordRequest req) {
        // 统一执行服务：校验在住状态、有效期、剩余次数、执行频次，并扣减权益、写入权益快照关联
        return careExecutionService.executeForWorker(workerId, req);
    }

    public List<NurseRecord> listOwnNurseRecords(Integer workerId, Integer customerId, String customerName) {
        if (customerId != null) {
            verifyOwnCustomer(workerId, customerId);
            return nurseService.listNurseRecords(null, customerId);
        }
        LambdaQueryWrapper<Customer> cw = new LambdaQueryWrapper<Customer>()
                .eq(Customer::getIsDeleted, 0)
                .eq(Customer::getUserId, workerId);
        if (StringUtils.hasText(customerName)) {
            cw.like(Customer::getCustomerName, customerName.trim());
        }
        List<Integer> customerIds = customerMapper.selectList(cw).stream().map(Customer::getId).collect(Collectors.toList());
        if (customerIds.isEmpty()) {
            return new ArrayList<>();
        }
        LambdaQueryWrapper<NurseRecord> lw = new LambdaQueryWrapper<NurseRecord>()
                .eq(NurseRecord::getIsDeleted, 0)
                .in(NurseRecord::getCustomerId, customerIds)
                .orderByDesc(NurseRecord::getNursingTime)
                .orderByDesc(NurseRecord::getId);
        List<NurseRecord> records = nurseRecordMapper.selectList(lw);
        nurseService.enrichNurseRecords(records);
        return records;
    }

    public void deleteOwnNurseRecord(Integer workerId, Integer recordId) {
        if (recordId == null) {
            throw new BusinessException(400, "护理记录ID不能为空");
        }
        NurseRecord record = nurseRecordMapper.selectById(recordId);
        if (record == null || record.getIsDeleted() == null || record.getIsDeleted() != 0) {
            throw new BusinessException(404, "护理记录不存在或已移除");
        }
        verifyOwnCustomer(workerId, record.getCustomerId());
        // 作废并返还已扣次数，保留作废痕迹（不物理删除、不静默改 is_deleted）
        UserContext.LoginUser op = UserContext.require();
        careExecutionService.voidRecord(recordId, "健康管家撤回护理记录", op.getNickname(), workerId);
    }

    // ===================== 健康管家：外出申请 =====================

    public List<Outward> listOwnOutwards(Integer workerId, String customerName) {
        List<Integer> customerIds = ownCustomerIds(workerId, customerName);
        if (customerIds.isEmpty()) {
            return new ArrayList<>();
        }
        List<Outward> list = outwardMapper.selectList(new LambdaQueryWrapper<Outward>()
                .eq(Outward::getIsDeleted, 0)
                .in(Outward::getCustomerId, customerIds)
                .orderByDesc(Outward::getId));
        enrichOutwards(list);
        return list;
    }

    private List<Integer> ownCustomerIds(Integer workerId, String customerName) {
        LambdaQueryWrapper<Customer> cw = new LambdaQueryWrapper<Customer>()
                .eq(Customer::getIsDeleted, 0)
                .eq(Customer::getUserId, workerId);
        if (StringUtils.hasText(customerName)) {
            cw.like(Customer::getCustomerName, customerName.trim());
        }
        return customerMapper.selectList(cw).stream().map(Customer::getId).collect(Collectors.toList());
    }

    public Outward applyOutward(Integer workerId, OutwardApplyRequest req) {
        if (req == null || req.getCustomerId() == null) {
            throw new BusinessException(400, "请选择申请外出的客户");
        }
        verifyOwnCustomer(workerId, req.getCustomerId());
        java.util.Map<String, Object> outStay = stayService.requireInResidence(req.getCustomerId());
        Long pendingOut = outwardMapper.selectCount(new LambdaQueryWrapper<Outward>()
                .eq(Outward::getCustomerId, req.getCustomerId()).eq(Outward::getIsDeleted, 0).eq(Outward::getAuditStatus, 0));
        if (pendingOut != null && pendingOut > 0) throw new BusinessException(400, "该客户已有待审批的外出申请，请勿重复提交");
        if (!StringUtils.hasText(req.getOutgoingReason())) {
            throw new BusinessException(400, "外出事由不能为空");
        }
        if (req.getOutgoingTime() == null || req.getExpectedReturnTime() == null) {
            throw new BusinessException(400, "外出时间和预计回院时间不能为空");
        }
        if (req.getExpectedReturnTime().isBefore(req.getOutgoingTime())) {
            throw new BusinessException(400, "预计回院时间不能早于外出时间");
        }
        Outward outward = new Outward();
        outward.setIsDeleted(0);
        outward.setCustomerId(req.getCustomerId());
        outward.setStayId(((Number) outStay.get("id")).longValue());
        outward.setEffectiveDate(req.getOutgoingTime().isBefore(LocalDate.now()) ? LocalDate.now() : req.getOutgoingTime());
        outward.setOutgoingReason(req.getOutgoingReason().trim());
        outward.setOutgoingTime(req.getOutgoingTime());
        outward.setExpectedReturnTime(req.getExpectedReturnTime());
        outward.setActualReturnTime(null);
        outward.setEscorted(req.getEscorted());
        outward.setRelation(req.getRelation());
        outward.setEscortedTel(req.getEscortedTel());
        outward.setRemarks(req.getRemarks());
        outward.setOutType(StringUtils.hasText(req.getOutType()) ? req.getOutType().trim() : "NORMAL");
        outward.setOverdueHandled(0);
        outward.setAuditStatus(0);
        outward.setAuditPerson(null);
        outward.setAuditTime(null);
        outwardMapper.insert(outward);
        List<Outward> single = new ArrayList<>();
        single.add(outward);
        enrichOutwards(single);
        return outward;
    }

    @Transactional
    public Outward registerReturn(Integer workerId, Integer outwardId, LocalDate actualReturnTime) {
        if (outwardId == null) {
            throw new BusinessException(400, "外出申请ID不能为空");
        }
        Outward outward = outwardMapper.selectById(outwardId);
        if (outward == null || !active(outward.getIsDeleted())) {
            throw new BusinessException(404, "外出申请不存在");
        }
        Customer customer = verifyOwnCustomer(workerId, outward.getCustomerId());
        if (!Integer.valueOf(1).equals(outward.getAuditStatus()) || outward.getExecutedAt() == null) {
            throw new BusinessException(400, "只有已审批通过且已生效的外出申请才能登记回院");
        }
        if (outward.getActualReturnTime() != null) {
            throw new BusinessException(400, "该外出申请已登记回院，请勿重复提交");
        }
        LocalDate returnTime = actualReturnTime == null ? LocalDate.now() : actualReturnTime;
        if (outward.getOutgoingTime() != null && returnTime.isBefore(outward.getOutgoingTime())) {
            throw new BusinessException(400, "实际回院时间不能早于外出时间");
        }
        if (returnTime.isAfter(LocalDate.now())) {
            throw new BusinessException(400, "实际回院时间不能晚于今天");
        }
        java.util.Map<String, Object> stay = stayService.requireInHouse(outward.getCustomerId());
        String stayStatus = String.valueOf(stay.get("status"));
        if (!StayService.OUT.equals(stayStatus) && !StayService.HOSPITAL.equals(stayStatus)) {
            throw new BusinessException(400, "客户当前并非外出/住院状态，无法登记回院");
        }
        outward.setActualReturnTime(returnTime);
        outwardMapper.updateById(outward);
        stayService.markReturn(((Number) stay.get("id")).longValue(), "回院登记（外出单#" + outwardId + "）");
        bedOpsService.notifyFamily(outward.getCustomerId(), "回院通知", "老人已回院",
                "老人【" + customer.getCustomerName() + "】已登记回院，床位恢复使用。");
        List<Outward> single = new ArrayList<>();
        single.add(outward);
        enrichOutwards(single);
        return outward;
    }

    // ===================== 健康管家：退住申请 =====================

    public List<Backdown> listOwnBackdowns(Integer workerId, String customerName) {
        List<Integer> customerIds = ownCustomerIds(workerId, customerName);
        if (customerIds.isEmpty()) {
            return new ArrayList<>();
        }
        List<Backdown> list = backdownMapper.selectList(new LambdaQueryWrapper<Backdown>()
                .eq(Backdown::getIsDeleted, 0)
                .in(Backdown::getCustomerId, customerIds)
                .orderByDesc(Backdown::getId));
        enrichBackdowns(list);
        return list;
    }

    public Backdown applyBackdown(Integer workerId, BackdownApplyRequest req) {
        if (req == null || req.getCustomerId() == null) {
            throw new BusinessException(400, "请选择申请退住的客户");
        }
        verifyOwnCustomer(workerId, req.getCustomerId());
        java.util.Map<String, Object> downStay = stayService.requireInHouse(req.getCustomerId());
        Long pendingDown = backdownMapper.selectCount(new LambdaQueryWrapper<Backdown>()
                .eq(Backdown::getCustomerId, req.getCustomerId()).eq(Backdown::getIsDeleted, 0).eq(Backdown::getAuditStatus, 0));
        if (pendingDown != null && pendingDown > 0) throw new BusinessException(400, "该客户已有待审批的退住/保留床位申请，请勿重复提交");
        if (req.getRetreatType() == null || req.getRetreatType() < 0 || req.getRetreatType() > 2) {
            throw new BusinessException(400, "请选择正确的退住类型");
        }
        if (!StringUtils.hasText(req.getRetreatReason())) {
            throw new BusinessException(400, "退住原因不能为空");
        }
        if (req.getRetreatTime() == null) {
            throw new BusinessException(400, "退住时间不能为空");
        }
        Backdown backdown = new Backdown();
        backdown.setIsDeleted(0);
        backdown.setCustomerId(req.getCustomerId());
        backdown.setStayId(((Number) downStay.get("id")).longValue());
        backdown.setEffectiveDate(req.getRetreatTime().isBefore(LocalDate.now()) ? LocalDate.now() : req.getRetreatTime());
        backdown.setRetreatType(req.getRetreatType());
        backdown.setRetreatReason(req.getRetreatReason().trim());
        backdown.setRetreatTime(req.getRetreatTime());
        backdown.setRemarks(req.getRemarks());
        backdown.setAuditStatus(0);
        backdown.setAuditPerson(null);
        backdown.setAuditTime(null);
        backdownMapper.insert(backdown);
        List<Backdown> single = new ArrayList<>();
        single.add(backdown);
        enrichBackdowns(single);
        return backdown;
    }

    // ===================== 管理员：审批退住/外出 =====================

    public List<Backdown> listAllBackdowns(String customerName) {
        LambdaQueryWrapper<Backdown> lw = new LambdaQueryWrapper<Backdown>()
                .eq(Backdown::getIsDeleted, 0);
        if (StringUtils.hasText(customerName)) {
            List<Integer> customerIds = customerMapper.selectList(new LambdaQueryWrapper<Customer>()
                            .like(Customer::getCustomerName, customerName.trim()))
                    .stream().map(Customer::getId).collect(Collectors.toList());
            if (customerIds.isEmpty()) {
                return new ArrayList<>();
            }
            lw.in(Backdown::getCustomerId, customerIds);
        }
        lw.orderByDesc(Backdown::getId);
        List<Backdown> list = backdownMapper.selectList(lw);
        enrichBackdowns(list);
        return list;
    }

    @Transactional
    public Backdown auditBackdown(Integer id, Integer auditStatus) {
        validateAuditStatus(auditStatus);
        Backdown backdown = backdownMapper.selectById(id);
        if (backdown == null || !active(backdown.getIsDeleted())) {
            throw new BusinessException(404, "退住申请不存在");
        }
        if (!Integer.valueOf(0).equals(backdown.getAuditStatus())) {
            throw new BusinessException(400, "该退住申请已审批，不能重复审批");
        }
        UserContext.LoginUser operator = UserContext.require();
        String operatorName = StringUtils.hasText(operator.getNickname()) ? operator.getNickname() : operator.getUsername();
        if (Integer.valueOf(1).equals(auditStatus)) {
            java.util.Map<String, Object> stay = stayService.findInHouseStay(backdown.getCustomerId());
            if (stay == null) throw new BusinessException(400, "该客户当前不在住，无法审批退住/保留床位申请");
            LocalDate eff = backdown.getRetreatTime() == null || backdown.getRetreatTime().isBefore(LocalDate.now()) ? LocalDate.now() : backdown.getRetreatTime();
            backdown.setEffectiveDate(eff);
            if (backdown.getStayId() == null) backdown.setStayId(((Number) stay.get("id")).longValue());
        }
        backdown.setAuditStatus(auditStatus);
        backdown.setAuditPerson(operatorName);
        backdown.setAuditTime(LocalDate.now());
        backdownMapper.updateById(backdown);
        if (Integer.valueOf(1).equals(auditStatus) && backdown.getEffectiveDate() != null && !backdown.getEffectiveDate().isAfter(LocalDate.now())) {
            executeBackdown(backdown, operatorName);
        }
        Backdown latest = backdownMapper.selectById(id);
        List<Backdown> single = new ArrayList<>();
        single.add(latest);
        enrichBackdowns(single);
        return latest;
    }

    /**
     * 退住申请生效执行（审批当日或到期调度调用）：正常/死亡退住生成结算单并关闭入住周期；保留床位生成锁床记录。
     * 幂等：executed_at 非空直接返回。
     */
    @Transactional
    public void executeBackdown(Backdown backdown, String operatorName) {
        if (backdown == null || backdown.getExecutedAt() != null) return;
        LocalDate eff = backdown.getEffectiveDate() == null ? LocalDate.now() : backdown.getEffectiveDate();
        java.util.Map<String, Object> stay = stayService.findInHouseStay(backdown.getCustomerId());
        int retreatType = backdown.getRetreatType() == null ? 0 : backdown.getRetreatType();
        if (stay != null) {
            Long stayId = ((Number) stay.get("id")).longValue();
            if (retreatType == 2) {
                LocalDate end = eff.plusDays(30);
                Integer bedId = stay.get("current_bed_id") == null ? null : ((Number) stay.get("current_bed_id")).intValue();
                Integer holdCount = jdbc.queryForObject("SELECT COUNT(*) FROM bed_hold WHERE stay_id = ? AND status = '生效中'", Integer.class, stayId);
                if (holdCount == null || holdCount == 0) {
                    jdbc.update("INSERT INTO bed_hold(customer_id, bed_id, hold_type, start_date, end_date, fee, status, remark, stay_id, created_by) VALUES(?,?,?,?,?,?, '生效中', ?, ?, ?)",
                            backdown.getCustomerId(), bedId, "保留床位", eff, end, java.math.BigDecimal.ZERO,
                            "退住申请(保留床位)#" + backdown.getId() + " 自动生成，默认保留30天", stayId, UserContext.getUserId());
                    if (bedId != null) jdbc.update("UPDATE bed SET bed_status = 3 WHERE id = ? AND current_stay_id = ?", bedId, stayId);
                }
                stayService.logStay(stayId, String.valueOf(stay.get("status")), String.valueOf(stay.get("status")), "保留床位生效至 " + end + "（申请#" + backdown.getId() + "）");
                bedOpsService.notifyFamily(backdown.getCustomerId(), "床位保留", "保留床位已生效", "老人床位已保留至 " + end + "，到期前请确认续费或办理退住。");
            } else {
                checkoutService.startSettlement(stayId, backdown.getId(), retreatType, eff,
                        backdown.getRetreatReason() == null ? "退住" : backdown.getRetreatReason());
            }
        }
        backdown.setExecutedAt(LocalDateTime.now());
        backdown.setExecutedBy(operatorName == null ? "系统" : operatorName);
        backdownMapper.updateById(backdown);
    }

    public List<Outward> listAllOutwards(String customerName) {
        LambdaQueryWrapper<Outward> lw = new LambdaQueryWrapper<Outward>()
                .eq(Outward::getIsDeleted, 0);
        if (StringUtils.hasText(customerName)) {
            List<Integer> customerIds = customerMapper.selectList(new LambdaQueryWrapper<Customer>()
                            .like(Customer::getCustomerName, customerName.trim()))
                    .stream().map(Customer::getId).collect(Collectors.toList());
            if (customerIds.isEmpty()) {
                return new ArrayList<>();
            }
            lw.in(Outward::getCustomerId, customerIds);
        }
        lw.orderByDesc(Outward::getId);
        List<Outward> list = outwardMapper.selectList(lw);
        enrichOutwards(list);
        return list;
    }

    @Transactional
    public Outward auditOutward(Integer id, Integer auditStatus) {
        validateAuditStatus(auditStatus);
        Outward outward = outwardMapper.selectById(id);
        if (outward == null || !active(outward.getIsDeleted())) {
            throw new BusinessException(404, "外出申请不存在");
        }
        if (!Integer.valueOf(0).equals(outward.getAuditStatus())) {
            throw new BusinessException(400, "该外出申请已审批，不能重复审批");
        }
        UserContext.LoginUser operator = UserContext.require();
        String operatorName = StringUtils.hasText(operator.getNickname()) ? operator.getNickname() : operator.getUsername();
        if (Integer.valueOf(1).equals(auditStatus)) {
            java.util.Map<String, Object> stay = stayService.findInHouseStay(outward.getCustomerId());
            if (stay == null) throw new BusinessException(400, "该客户当前不在住，无法审批外出申请");
            if (!StayService.IN_RESIDENCE.equals(String.valueOf(stay.get("status")))) {
                throw new BusinessException(400, "该客户当前已是外出/住院状态，不能重复审批外出");
            }
            LocalDate eff = outward.getOutgoingTime() == null || outward.getOutgoingTime().isBefore(LocalDate.now()) ? LocalDate.now() : outward.getOutgoingTime();
            outward.setEffectiveDate(eff);
            if (outward.getStayId() == null) outward.setStayId(((Number) stay.get("id")).longValue());
        }
        outward.setAuditStatus(auditStatus);
        outward.setAuditPerson(operatorName);
        outward.setAuditTime(LocalDate.now());
        outwardMapper.updateById(outward);
        if (Integer.valueOf(1).equals(auditStatus) && outward.getEffectiveDate() != null && !outward.getEffectiveDate().isAfter(LocalDate.now())) {
            executeOutward(outward, operatorName);
        }
        Outward latest = outwardMapper.selectById(id);
        List<Outward> single = new ArrayList<>();
        single.add(latest);
        enrichOutwards(single);
        return latest;
    }

    /** 外出审批通过后的生效执行（审批当日或到期调度调用） */
    @Transactional
    public void executeOutward(Outward outward, String operatorName) {
        if (outward == null || outward.getExecutedAt() != null) return;
        java.util.Map<String, Object> stay = stayService.findInHouseStay(outward.getCustomerId());
        if (stay != null && StayService.IN_RESIDENCE.equals(String.valueOf(stay.get("status")))) {
            stayService.markOut(((Number) stay.get("id")).longValue(), outward.getOutType(), "外出申请生效（#" + outward.getId() + "）");
            List<Map<String, Object>> customers = jdbc.queryForList("SELECT customer_name FROM customer WHERE id = ?", outward.getCustomerId());
            String name = customers.isEmpty() ? "" : String.valueOf(customers.get(0).get("customer_name"));
            bedOpsService.notifyFamily(outward.getCustomerId(), "外出通知", "外出申请已生效",
                    "老人【" + name + "】的外出申请已审核通过并生效，请留意预计回院时间并及时登记回院。");
        }
        outward.setExecutedAt(LocalDateTime.now());
        outward.setExecutedBy(operatorName == null ? "系统" : operatorName);
        outwardMapper.updateById(outward);
    }

    private void validateAuditStatus(Integer auditStatus) {
        if (auditStatus == null || (auditStatus != 1 && auditStatus != 2)) {
            throw new BusinessException(400, "审批结果只能为通过(1)或不通过(2)");
        }
    }

    private void enrichOutwards(List<Outward> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        Map<Integer, Customer> customerMap = loadCustomers(list.stream().map(Outward::getCustomerId).collect(Collectors.toSet()));
        Map<Integer, Bed> bedMap = loadBeds(customerMap.values());
        for (Outward o : list) {
            Customer c = customerMap.get(o.getCustomerId());
            if (c != null) {
                o.setCustomerName(c.getCustomerName());
                o.setCustomerRoomNo(c.getRoomNo());
                Bed bed = c.getBedId() == null ? null : bedMap.get(c.getBedId());
                o.setCustomerBedNo(bed == null ? null : bed.getBedNo());
            }
        }
    }

    private void enrichBackdowns(List<Backdown> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        Map<Integer, Customer> customerMap = loadCustomers(list.stream().map(Backdown::getCustomerId).collect(Collectors.toSet()));
        Map<Integer, Bed> bedMap = loadBeds(customerMap.values());
        for (Backdown b : list) {
            Customer c = customerMap.get(b.getCustomerId());
            if (c != null) {
                b.setCustomerName(c.getCustomerName());
                b.setCustomerRoomNo(c.getRoomNo());
                Bed bed = c.getBedId() == null ? null : bedMap.get(c.getBedId());
                b.setCustomerBedNo(bed == null ? null : bed.getBedNo());
            }
        }
    }

    private Map<Integer, Customer> loadCustomers(Set<Integer> ids) {
        Map<Integer, Customer> map = new HashMap<>();
        Set<Integer> clean = ids.stream().filter(Objects::nonNull).collect(Collectors.toSet());
        if (!clean.isEmpty()) {
            for (Customer c : customerMapper.selectBatchIds(clean)) {
                map.put(c.getId(), c);
            }
        }
        return map;
    }

    private Map<Integer, Bed> loadBeds(Iterable<Customer> customers) {
        Set<Integer> bedIds = new HashSet<>();
        for (Customer c : customers) {
            if (c.getBedId() != null) {
                bedIds.add(c.getBedId());
            }
        }
        Map<Integer, Bed> map = new HashMap<>();
        if (!bedIds.isEmpty()) {
            for (Bed b : bedMapper.selectBatchIds(bedIds)) {
                map.put(b.getId(), b);
            }
        }
        return map;
    }

    // ===================== 管理员：健康管家服务对象设置 =====================

    public List<User> listHealthWorkers(String name) {
        LambdaQueryWrapper<User> lw = new LambdaQueryWrapper<User>()
                .eq(User::getIsDeleted, 0)
                .eq(User::getRoleId, 2);
        if (StringUtils.hasText(name)) {
            lw.and(w -> w.like(User::getNickname, name.trim()).or().like(User::getUsername, name.trim()));
        }
        lw.orderByAsc(User::getId);
        List<User> workers = userMapper.selectList(lw);
        if (workers.isEmpty()) {
            return workers;
        }
        List<Customer> served = customerMapper.selectList(new LambdaQueryWrapper<Customer>()
                .eq(Customer::getIsDeleted, 0).isNotNull(Customer::getUserId));
        Map<Integer, Long> counts = served.stream()
                .filter(c -> c.getUserId() != null && c.getUserId() > 0)
                .collect(Collectors.groupingBy(Customer::getUserId, Collectors.counting()));
        for (User worker : workers) {
            worker.setRoleName("健康管家");
            worker.setPassword(null);
            worker.setCustomerCount(counts.getOrDefault(worker.getId(), 0L).intValue());
        }
        return workers;
    }

    public List<Customer> listWorkerCustomers(Integer workerId, String name) {
        verifyWorker(workerId);
        LambdaQueryWrapper<Customer> lw = new LambdaQueryWrapper<Customer>()
                .eq(Customer::getIsDeleted, 0)
                .eq(Customer::getUserId, workerId)
                .inSql(Customer::getId, "SELECT customer_id FROM stay WHERE status IN ('IN_RESIDENCE','OUT','HOSPITAL')");
        if (StringUtils.hasText(name)) {
            lw.like(Customer::getCustomerName, name.trim());
        }
        lw.orderByAsc(Customer::getId);
        List<Customer> list = customerMapper.selectList(lw);
        customerService.enrichCustomers(list);
        return list;
    }

    public List<Customer> listUnassignedCustomers(String name) {
        LambdaQueryWrapper<Customer> lw = new LambdaQueryWrapper<Customer>()
                .eq(Customer::getIsDeleted, 0)
                .inSql(Customer::getId, "SELECT customer_id FROM stay WHERE status IN ('RESERVED','IN_RESIDENCE','OUT','HOSPITAL')")
                .and(w -> w.isNull(Customer::getUserId).or().eq(Customer::getUserId, -1).or().eq(Customer::getUserId, 0));
        if (StringUtils.hasText(name)) {
            lw.like(Customer::getCustomerName, name.trim());
        }
        lw.orderByAsc(Customer::getId);
        List<Customer> list = customerMapper.selectList(lw);
        customerService.enrichCustomers(list);
        return list;
    }

    @Transactional
    public List<Customer> assignCustomers(Integer workerId, List<Integer> customerIds) {
        verifyWorker(workerId);
        if (customerIds == null || customerIds.isEmpty()) {
            throw new BusinessException(400, "请选择要添加的客户");
        }
        for (Integer customerId : new HashSet<>(customerIds)) {
            if (customerId == null) {
                continue;
            }
            Customer customer = customerService.getActiveCustomer(customerId);
            stayService.requireInHouse(customerId);
            Integer currentWorker = customer.getUserId();
            if (currentWorker != null && currentWorker != -1 && currentWorker != 0) {
                throw new BusinessException(400, "客户【" + customer.getCustomerName() + "】已有健康管家，请先移除后再设置");
            }
            stayService.syncWorker(customerId, workerId);
        }
        return listWorkerCustomers(workerId, null);
    }

    public List<Customer> removeWorkerCustomer(Integer workerId, Integer customerId) {
        verifyWorker(workerId);
        Customer customer = customerService.getActiveCustomer(customerId);
        if (!Objects.equals(customer.getUserId(), workerId)) {
            throw new BusinessException(400, "该客户不是此健康管家的服务对象");
        }
        // 仅解除服务关系，不影响客户已有的护理记录
        stayService.syncWorker(customerId, -1);
        return listWorkerCustomers(workerId, null);
    }
}
