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

    public HealthService(CustomerMapper customerMapper, BedMapper bedMapper, UserMapper userMapper,
                         CustomerNurseItemMapper customerNurseItemMapper, NurseRecordMapper nurseRecordMapper,
                         OutwardMapper outwardMapper, BackdownMapper backdownMapper,
                         CustomerService customerService, NurseService nurseService, BedOpsService bedOpsService) {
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
    }

    private boolean active(Integer deleted) {
        return deleted == null || deleted == 0;
    }

    private Customer verifyOwnCustomer(Integer workerId, Integer customerId) {
        Customer customer = customerService.getActiveCustomer(customerId);
        if (!Objects.equals(customer.getUserId(), workerId)) {
            throw new BusinessException(403, "该客户不在您的服务范围内");
        }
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
                .eq(Customer::getUserId, workerId);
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
        if (req == null || req.getCustomerId() == null) {
            throw new BusinessException(400, "请选择客户");
        }
        verifyOwnCustomer(workerId, req.getCustomerId());
        int count = req.getNursingCount() == null ? 1 : req.getNursingCount();
        if (count <= 0) {
            throw new BusinessException(400, "护理数量必须大于0");
        }
        LocalDateTime nursingTime = req.getNursingTime() == null ? LocalDateTime.now() : req.getNursingTime();
        CustomerNurseItem target = null;
        if (req.getCustomerNurseItemId() != null) {
            target = customerNurseItemMapper.selectById(req.getCustomerNurseItemId());
            if (target == null || !active(target.getIsDeleted())
                    || !Objects.equals(target.getCustomerId(), req.getCustomerId())) {
                throw new BusinessException(400, "客户护理项目不存在或已移除");
            }
            if (req.getItemId() == null) {
                req.setItemId(target.getItemId());
            } else if (!Objects.equals(target.getItemId(), req.getItemId())) {
                throw new BusinessException(400, "护理项目与客户护理记录不匹配");
            }
        } else {
            if (req.getItemId() == null) {
                throw new BusinessException(400, "请选择护理项目");
            }
            List<CustomerNurseItem> items = customerNurseItemMapper.selectList(new LambdaQueryWrapper<CustomerNurseItem>()
                    .eq(CustomerNurseItem::getCustomerId, req.getCustomerId())
                    .eq(CustomerNurseItem::getItemId, req.getItemId())
                    .and(w -> w.isNull(CustomerNurseItem::getIsDeleted).or().eq(CustomerNurseItem::getIsDeleted, 0))
                    .orderByDesc(CustomerNurseItem::getId));
            if (items.isEmpty()) {
                throw new BusinessException(400, "该客户未购买此护理项目，无法进行护理");
            }
            target = items.get(0);
        }
        NurseRecord record = new NurseRecord();
        record.setIsDeleted(0);
        record.setCustomerId(req.getCustomerId());
        record.setItemId(req.getItemId());
        record.setNursingTime(nursingTime);
        record.setNursingContent(req.getNursingContent());
        record.setNursingCount(count);
        record.setUserId(workerId);
        nurseRecordMapper.insert(record);

        // 生成护理记录的同时更新客户该项目的剩余护理数量
        int remaining = (target.getNurseNumber() == null ? 0 : target.getNurseNumber()) - count;
        target.setNurseNumber(remaining);
        customerNurseItemMapper.updateById(target);

        List<NurseRecord> single = new ArrayList<>();
        single.add(record);
        nurseService.enrichNurseRecords(single);
        return record;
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
        record.setIsDeleted(1);
        nurseRecordMapper.updateById(record);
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
        LocalDate returnTime = actualReturnTime == null ? LocalDate.now() : actualReturnTime;
        if (outward.getOutgoingTime() != null && returnTime.isBefore(outward.getOutgoingTime())) {
            throw new BusinessException(400, "实际回院时间不能早于外出时间");
        }
        outward.setActualReturnTime(returnTime);
        outwardMapper.updateById(outward);
        // 已审批通过的外出申请，登记回院后床位恢复为“有人”
        if (Integer.valueOf(1).equals(outward.getAuditStatus()) && customer.getBedId() != null) {
            Bed bed = bedMapper.selectById(customer.getBedId());
            if (bed != null && Integer.valueOf(3).equals(bed.getBedStatus())) {
                bed.setBedStatus(2);
                bedMapper.updateById(bed);
            }
        }
        bedOpsService.markReturn(outward.getCustomerId());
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
        backdown.setAuditStatus(auditStatus);
        backdown.setAuditPerson(StringUtils.hasText(operator.getNickname()) ? operator.getNickname() : operator.getUsername());
        backdown.setAuditTime(LocalDate.now());
        backdownMapper.updateById(backdown);

        // 正常退住、死亡退住审核通过后，当前床位状态改为空闲；保留床位不变
        if (Integer.valueOf(1).equals(auditStatus)
                && (Integer.valueOf(0).equals(backdown.getRetreatType()) || Integer.valueOf(1).equals(backdown.getRetreatType()))) {
            Customer customer = customerMapper.selectById(backdown.getCustomerId());
            if (customer != null && active(customer.getIsDeleted())) {
                bedOpsService.finalizeDeparture(backdown.getCustomerId(), backdown.getRetreatType(), customer.getBedId());
            }
        }
        List<Backdown> single = new ArrayList<>();
        single.add(backdown);
        enrichBackdowns(single);
        return backdown;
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
        outward.setAuditStatus(auditStatus);
        outward.setAuditPerson(StringUtils.hasText(operator.getNickname()) ? operator.getNickname() : operator.getUsername());
        outward.setAuditTime(LocalDate.now());
        outwardMapper.updateById(outward);

        // 外出申请审核通过后，当前床位状态改为“外出”
        if (Integer.valueOf(1).equals(auditStatus)) {
            Customer customer = customerMapper.selectById(outward.getCustomerId());
            if (customer != null && active(customer.getIsDeleted()) && customer.getBedId() != null) {
                Bed bed = bedMapper.selectById(customer.getBedId());
                if (bed != null) {
                    bed.setBedStatus(3);
                    bedMapper.updateById(bed);
                }
                bedOpsService.markOutwardStart(outward.getCustomerId(), outward.getOutType());
                bedOpsService.notifyFamily(outward.getCustomerId(), "外出通知", "外出申请已通过",
                        "老人【" + customer.getCustomerName() + "】的外出申请已审核通过，请留意预计回院时间并及时登记回院。");
            }
        }
        List<Outward> single = new ArrayList<>();
        single.add(outward);
        enrichOutwards(single);
        return outward;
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
                .eq(Customer::getUserId, workerId);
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
            Integer currentWorker = customer.getUserId();
            if (currentWorker != null && currentWorker != -1 && currentWorker != 0) {
                throw new BusinessException(400, "客户【" + customer.getCustomerName() + "】已有健康管家，请先移除后再设置");
            }
            customerMapper.update(null, new LambdaUpdateWrapper<Customer>()
                    .eq(Customer::getId, customerId)
                    .set(Customer::getUserId, workerId));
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
        customerMapper.update(null, new LambdaUpdateWrapper<Customer>()
                .eq(Customer::getId, customerId)
                .set(Customer::getUserId, -1));
        return listWorkerCustomers(workerId, null);
    }
}
