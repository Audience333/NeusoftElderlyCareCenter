package com.neusoft.elderlycare.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.neusoft.elderlycare.common.BusinessException;
import com.neusoft.elderlycare.dto.CustomerSaveRequest;
import com.neusoft.elderlycare.entity.Bed;
import com.neusoft.elderlycare.entity.BedDetails;
import com.neusoft.elderlycare.entity.Customer;
import com.neusoft.elderlycare.entity.CustomerNurseItem;
import com.neusoft.elderlycare.entity.NurseLevel;
import com.neusoft.elderlycare.entity.User;
import com.neusoft.elderlycare.mapper.BedDetailsMapper;
import com.neusoft.elderlycare.mapper.BedMapper;
import com.neusoft.elderlycare.mapper.CustomerMapper;
import com.neusoft.elderlycare.mapper.CustomerNurseItemMapper;
import com.neusoft.elderlycare.mapper.NurseLevelMapper;
import com.neusoft.elderlycare.mapper.UserMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class CustomerService {

    private final CustomerMapper customerMapper;
    private final BedMapper bedMapper;
    private final BedDetailsMapper bedDetailsMapper;
    private final NurseLevelMapper nurseLevelMapper;
    private final UserMapper userMapper;
    private final CustomerNurseItemMapper customerNurseItemMapper;
    private final BedOpsService bedOpsService;

    public CustomerService(CustomerMapper customerMapper, BedMapper bedMapper, BedDetailsMapper bedDetailsMapper,
                           NurseLevelMapper nurseLevelMapper, UserMapper userMapper,
                           CustomerNurseItemMapper customerNurseItemMapper, BedOpsService bedOpsService) {
        this.customerMapper = customerMapper;
        this.bedMapper = bedMapper;
        this.bedDetailsMapper = bedDetailsMapper;
        this.nurseLevelMapper = nurseLevelMapper;
        this.userMapper = userMapper;
        this.customerNurseItemMapper = customerNurseItemMapper;
        this.bedOpsService = bedOpsService;
    }

    /**
     * 查询客户列表。type：0-自理老人（未配置护理项目），1-护理老人（配置有护理项目），null-全部
     */
    public List<Customer> listCustomers(String name, Integer type) {
        QueryWrapper<Customer> qw = new QueryWrapper<>();
        qw.eq("is_deleted", 0);
        if (StringUtils.hasText(name)) {
            qw.like("customer_name", name.trim());
        }
        String existsSql = "select 1 from customernurseitem cni where cni.custormer_id = customer.id "
                + "and (cni.is_deleted is null or cni.is_deleted = 0)";
        if (Integer.valueOf(1).equals(type)) {
            qw.exists(existsSql);
        } else if (Integer.valueOf(0).equals(type)) {
            qw.notExists(existsSql);
        }
        qw.orderByAsc("id");
        List<Customer> customers = customerMapper.selectList(qw);
        enrichCustomers(customers);
        return customers;
    }

    public Customer getActiveCustomer(Integer id) {
        if (id == null) {
            throw new BusinessException(400, "客户ID不能为空");
        }
        Customer customer = customerMapper.selectById(id);
        if (customer == null || customer.getIsDeleted() == null || customer.getIsDeleted() != 0) {
            throw new BusinessException(404, "客户不存在或已被删除");
        }
        return customer;
    }

    public Customer getCustomerDetail(Integer id) {
        Customer customer = getActiveCustomer(id);
        enrichCustomers(List.of(customer));
        return customer;
    }

    @Transactional
    public Customer createCustomer(CustomerSaveRequest req) {
        validateRequest(req);
        checkIdCard(req.getIdcard(), null);
        Bed bed = validateBedForRoom(req.getBedId(), req.getRoomNo());
        if (!bedOpsService.isAvailable(bed)) {
            throw new BusinessException(400, "所选床位当前不可用（可能处于维修、待清洁消毒或停用状态）");
        }
        Customer customer = new Customer();
        copyRequest(customer, req, bed);
        customer.setIsDeleted(0);
        customer.setUserId(-1);
        customer.setLevelId(null);
        customer.setBuildingNo("606");
        customer.setRoomNo(String.valueOf(bed.getRoomNo()));
        customer.setBedId(bed.getId());
        customerMapper.insert(customer);

        BedDetails details = new BedDetails();
        details.setStartDate(req.getCheckinDate());
        details.setEndDate(req.getExpirationDate());
        details.setBedDetails("606#" + bed.getBedNo());
        details.setCustomerId(customer.getId());
        details.setBedId(bed.getId());
        details.setIsDeleted(0);
        bedDetailsMapper.insert(details);

        bed.setBedStatus(2);
        bedMapper.updateById(bed);
        return getCustomerDetail(customer.getId());
    }

    @Transactional
    public Customer updateCustomer(Integer id, CustomerSaveRequest req) {
        Customer existing = getActiveCustomer(id);
        validateRequest(req);
        checkIdCard(req.getIdcard(), id);
        Bed newBed = validateBedForRoom(req.getBedId(), req.getRoomNo());
        boolean bedChanged = !Objects.equals(existing.getBedId(), newBed.getId());
        LocalDate today = LocalDate.now();

        if (bedChanged) {
            if (!bedOpsService.isAvailable(newBed)) {
                throw new BusinessException(400, "只能调换到空闲可用的床位");
            }
            Bed oldBed = existing.getBedId() == null ? null : bedMapper.selectById(existing.getBedId());
            if (oldBed != null) {
                bedOpsService.releaseBedAfterLeaving(oldBed.getId(), false, "客户换房释放旧床位");
            }
            List<BedDetails> activeDetails = getActiveBedDetails(id);
            for (BedDetails d : activeDetails) {
                d.setIsDeleted(1);
                d.setEndDate(today);
                bedDetailsMapper.updateById(d);
            }
            BedDetails details = new BedDetails();
            details.setStartDate(today);
            details.setEndDate(req.getExpirationDate());
            details.setBedDetails("606#" + newBed.getBedNo());
            details.setCustomerId(id);
            details.setBedId(newBed.getId());
            details.setIsDeleted(0);
            bedDetailsMapper.insert(details);
            newBed.setBedStatus(2);
            bedMapper.updateById(newBed);
        } else {
            List<BedDetails> activeDetails = getActiveBedDetails(id);
            for (BedDetails d : activeDetails) {
                d.setStartDate(req.getCheckinDate());
                d.setEndDate(req.getExpirationDate());
                bedDetailsMapper.updateById(d);
            }
        }

        LocalDate oldExpiration = existing.getExpirationDate();
        copyRequest(existing, req, newBed);
        existing.setBuildingNo("606");
        existing.setRoomNo(String.valueOf(newBed.getRoomNo()));
        existing.setBedId(newBed.getId());
        if (bedChanged) {
            // 换床时开始日期相关字段已按当天生成床位详情，客户入住日期仍以表单为准
            existing.setCheckinDate(req.getCheckinDate());
        }
        if (!Objects.equals(oldExpiration, req.getExpirationDate())) {
            for (BedDetails d : getActiveBedDetails(id)) {
                d.setEndDate(req.getExpirationDate());
                bedDetailsMapper.updateById(d);
            }
        }
        customerMapper.updateById(existing);
        return getCustomerDetail(id);
    }

    @Transactional
    public void deleteCustomer(Integer id) {
        Customer customer = getActiveCustomer(id);
        customer.setIsDeleted(1);
        customerMapper.updateById(customer);
        Set<Integer> bedIds = new HashSet<>();
        if (customer.getBedId() != null) {
            bedIds.add(customer.getBedId());
        }
        for (BedDetails d : getActiveBedDetails(id)) {
            d.setIsDeleted(1);
            bedDetailsMapper.updateById(d);
            if (d.getBedId() != null) {
                bedIds.add(d.getBedId());
            }
        }
        boolean terminal = StringUtils.hasText(customer.getIsolationType());
        for (Integer bedId : bedIds) {
            bedOpsService.releaseBedAfterLeaving(bedId, terminal, "删除客户释放床位");
        }
        customerMapper.update(null, new LambdaUpdateWrapper<Customer>()
                .eq(Customer::getId, id)
                .set(Customer::getStayStatus, "DISCHARGED")
                .set(Customer::getIsolationType, null));
    }

    public List<BedDetails> getActiveBedDetails(Integer customerId) {
        return bedDetailsMapper.selectList(new LambdaQueryWrapper<BedDetails>()
                .eq(BedDetails::getCustomerId, customerId)
                .and(w -> w.isNull(BedDetails::getIsDeleted).or().eq(BedDetails::getIsDeleted, 0))
                .orderByDesc(BedDetails::getId));
    }

    /**
     * 组装客户展示信息：床号、护理级别、健康管家、是否配置护理项目
     */
    public void enrichCustomers(List<Customer> customers) {
        if (customers == null || customers.isEmpty()) {
            return;
        }
        Set<Integer> bedIds = customers.stream().map(Customer::getBedId).filter(Objects::nonNull).collect(Collectors.toSet());
        Set<Integer> levelIds = customers.stream().map(Customer::getLevelId).filter(Objects::nonNull).collect(Collectors.toSet());
        Set<Integer> userIds = customers.stream().map(Customer::getUserId).filter(id -> id != null && id > 0).collect(Collectors.toSet());
        Set<Integer> customerIds = customers.stream().map(Customer::getId).collect(Collectors.toSet());

        Map<Integer, Bed> bedMap = new HashMap<>();
        if (!bedIds.isEmpty()) {
            for (Bed bed : bedMapper.selectBatchIds(bedIds)) {
                bedMap.put(bed.getId(), bed);
            }
        }
        Map<Integer, NurseLevel> levelMap = new HashMap<>();
        if (!levelIds.isEmpty()) {
            for (NurseLevel level : nurseLevelMapper.selectBatchIds(levelIds)) {
                levelMap.put(level.getId(), level);
            }
        }
        Map<Integer, User> userMap = new HashMap<>();
        if (!userIds.isEmpty()) {
            for (User user : userMapper.selectBatchIds(userIds)) {
                userMap.put(user.getId(), user);
            }
        }
        Set<Integer> nursingCustomerIds = activeNursingCustomerIds(customerIds);
        for (Customer c : customers) {
            Bed bed = c.getBedId() == null ? null : bedMap.get(c.getBedId());
            c.setBedNo(bed == null ? null : bed.getBedNo());
            if (bed != null && c.getRoomNo() == null) {
                c.setRoomNo(String.valueOf(bed.getRoomNo()));
            }
            NurseLevel level = c.getLevelId() == null ? null : levelMap.get(c.getLevelId());
            c.setLevelName(level == null ? null : level.getLevelName());
            User user = c.getUserId() == null ? null : userMap.get(c.getUserId());
            c.setUserName(user == null ? null : user.getNickname());
            c.setNursing(nursingCustomerIds.contains(c.getId()));
        }
    }

    public Set<Integer> activeNursingCustomerIds(Collection<Integer> customerIds) {
        if (customerIds == null || customerIds.isEmpty()) {
            return new HashSet<>();
        }
        List<CustomerNurseItem> items = customerNurseItemMapper.selectList(new LambdaQueryWrapper<CustomerNurseItem>()
                .in(CustomerNurseItem::getCustomerId, customerIds)
                .and(w -> w.isNull(CustomerNurseItem::getIsDeleted).or().eq(CustomerNurseItem::getIsDeleted, 0)));
        return items.stream().map(CustomerNurseItem::getCustomerId).collect(Collectors.toSet());
    }

    private void checkIdCard(String idcard, Integer excludeId) {
        if (!StringUtils.hasText(idcard)) {
            return;
        }
        LambdaQueryWrapper<Customer> lw = new LambdaQueryWrapper<Customer>()
                .eq(Customer::getIdcard, idcard.trim())
                .eq(Customer::getIsDeleted, 0);
        if (excludeId != null) {
            lw.ne(Customer::getId, excludeId);
        }
        Long count = customerMapper.selectCount(lw);
        if (count != null && count > 0) {
            throw new BusinessException(400, "该身份证号已登记入住");
        }
    }

    private Bed validateBedForRoom(Integer bedId, String roomNo) {
        if (bedId == null) {
            throw new BusinessException(400, "请选择床位");
        }
        Bed bed = bedMapper.selectById(bedId);
        if (bed == null) {
            throw new BusinessException(400, "所选床位不存在");
        }
        if (StringUtils.hasText(roomNo) && !String.valueOf(bed.getRoomNo()).equals(roomNo.trim())) {
            throw new BusinessException(400, "所选床位不属于当前房间");
        }
        return bed;
    }

    private void validateRequest(CustomerSaveRequest req) {
        if (req == null) {
            throw new BusinessException(400, "客户信息不能为空");
        }
        if (!StringUtils.hasText(req.getCustomerName())) {
            throw new BusinessException(400, "客户姓名不能为空");
        }
        if (req.getCustomerSex() == null || (req.getCustomerSex() != 0 && req.getCustomerSex() != 1)) {
            throw new BusinessException(400, "请选择正确的性别");
        }
        if (!StringUtils.hasText(req.getIdcard())) {
            throw new BusinessException(400, "身份证号不能为空");
        }
        if (!StringUtils.hasText(req.getBloodType())) {
            throw new BusinessException(400, "血型不能为空");
        }
        if (!StringUtils.hasText(req.getContactTel())) {
            throw new BusinessException(400, "联系电话不能为空");
        }
        if (req.getCheckinDate() == null || req.getExpirationDate() == null) {
            throw new BusinessException(400, "入住时间和合同到期时间不能为空");
        }
        if (req.getExpirationDate().isBefore(req.getCheckinDate())) {
            throw new BusinessException(400, "合同到期时间不能早于入住时间");
        }
        if (req.getBirthday() == null && req.getCustomerAge() == null) {
            throw new BusinessException(400, "出生日期不能为空");
        }
        if (req.getBirthday() != null && req.getBirthday().isAfter(LocalDate.now())) {
            throw new BusinessException(400, "出生日期不能晚于今天");
        }
    }

    private void copyRequest(Customer customer, CustomerSaveRequest req, Bed bed) {
        customer.setCustomerName(req.getCustomerName().trim());
        customer.setCustomerSex(req.getCustomerSex());
        customer.setIdcard(req.getIdcard().trim());
        customer.setBirthday(req.getBirthday());
        if (req.getBirthday() != null) {
            customer.setCustomerAge(Math.max(0, Period.between(req.getBirthday(), LocalDate.now()).getYears()));
        } else if (req.getCustomerAge() != null) {
            customer.setCustomerAge(req.getCustomerAge());
        }
        customer.setBloodType(req.getBloodType());
        customer.setFamilyMember(req.getFamilyMember());
        customer.setContactTel(req.getContactTel());
        customer.setBuildingNo("606");
        customer.setRoomNo(String.valueOf(bed.getRoomNo()));
        customer.setBedId(bed.getId());
        customer.setCheckinDate(req.getCheckinDate());
        customer.setExpirationDate(req.getExpirationDate());
        customer.setPsychosomaticState(req.getPsychosomaticState());
        customer.setAttention(req.getAttention());
        customer.setHeight(req.getHeight());
        customer.setWeight(req.getWeight());
        if (StringUtils.hasText(req.getFilepath())) {
            customer.setFilepath(req.getFilepath());
        } else if (!StringUtils.hasText(customer.getFilepath())) {
            customer.setFilepath("@/assets/tou.png");
        }
        if (!StringUtils.hasText(customer.getStayStatus())) {
            customer.setStayStatus("IN_RESIDENCE");
        }
        if (StringUtils.hasText(req.getStayType())) {
            customer.setStayType(req.getStayType());
        } else if (!StringUtils.hasText(customer.getStayType())) {
            customer.setStayType("LONG_TERM");
        }
        if (req.getAdmissionSource() != null) {
            customer.setAdmissionSource(req.getAdmissionSource());
        }
    }
}
