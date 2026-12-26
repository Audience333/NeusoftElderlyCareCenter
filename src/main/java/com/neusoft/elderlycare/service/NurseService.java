package com.neusoft.elderlycare.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.neusoft.elderlycare.common.BusinessException;
import com.neusoft.elderlycare.dto.LevelRequest;
import com.neusoft.elderlycare.dto.PurchaseItem;
import com.neusoft.elderlycare.dto.PurchaseRequest;
import com.neusoft.elderlycare.dto.RenewRequest;
import com.neusoft.elderlycare.entity.Customer;
import com.neusoft.elderlycare.entity.CustomerNurseItem;
import com.neusoft.elderlycare.entity.NurseContent;
import com.neusoft.elderlycare.entity.NurseLevel;
import com.neusoft.elderlycare.entity.NurseLevelItem;
import com.neusoft.elderlycare.entity.NurseRecord;
import com.neusoft.elderlycare.entity.User;
import com.neusoft.elderlycare.mapper.CustomerMapper;
import com.neusoft.elderlycare.mapper.CustomerNurseItemMapper;
import com.neusoft.elderlycare.mapper.NurseContentMapper;
import com.neusoft.elderlycare.mapper.NurseLevelItemMapper;
import com.neusoft.elderlycare.mapper.NurseLevelMapper;
import com.neusoft.elderlycare.mapper.NurseRecordMapper;
import com.neusoft.elderlycare.mapper.UserMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class NurseService {

    private final NurseLevelMapper nurseLevelMapper;
    private final NurseLevelItemMapper nurseLevelItemMapper;
    private final NurseContentMapper nurseContentMapper;
    private final CustomerNurseItemMapper customerNurseItemMapper;
    private final NurseRecordMapper nurseRecordMapper;
    private final CustomerMapper customerMapper;
    private final UserMapper userMapper;
    private final CustomerService customerService;

    public NurseService(NurseLevelMapper nurseLevelMapper, NurseLevelItemMapper nurseLevelItemMapper,
                        NurseContentMapper nurseContentMapper, CustomerNurseItemMapper customerNurseItemMapper,
                        NurseRecordMapper nurseRecordMapper, CustomerMapper customerMapper, UserMapper userMapper,
                        CustomerService customerService) {
        this.nurseLevelMapper = nurseLevelMapper;
        this.nurseLevelItemMapper = nurseLevelItemMapper;
        this.nurseContentMapper = nurseContentMapper;
        this.customerNurseItemMapper = customerNurseItemMapper;
        this.nurseRecordMapper = nurseRecordMapper;
        this.customerMapper = customerMapper;
        this.userMapper = userMapper;
        this.customerService = customerService;
    }

    private boolean active(Integer deleted) {
        return deleted == null || deleted == 0;
    }

    // ===================== 护理级别 =====================

    public List<NurseLevel> listLevels(Integer status) {
        LambdaQueryWrapper<NurseLevel> lw = new LambdaQueryWrapper<NurseLevel>()
                .and(w -> w.isNull(NurseLevel::getIsDeleted).or().eq(NurseLevel::getIsDeleted, 0));
        if (status == null) {
            lw.eq(NurseLevel::getLevelStatus, 1);
        } else if (status == 1 || status == 2) {
            lw.eq(NurseLevel::getLevelStatus, status);
        }
        lw.orderByAsc(NurseLevel::getId);
        List<NurseLevel> levels = nurseLevelMapper.selectList(lw);
        if (levels.isEmpty()) {
            return levels;
        }
        List<NurseLevelItem> allItems = nurseLevelItemMapper.selectList(null);
        Map<Integer, Long> itemCounts = allItems.stream()
                .collect(Collectors.groupingBy(NurseLevelItem::getLevelId, Collectors.counting()));
        List<Customer> customers = customerMapper.selectList(new LambdaQueryWrapper<Customer>()
                .eq(Customer::getIsDeleted, 0).isNotNull(Customer::getLevelId));
        Map<Integer, Long> customerCounts = customers.stream()
                .collect(Collectors.groupingBy(Customer::getLevelId, Collectors.counting()));
        for (NurseLevel level : levels) {
            level.setItemCount(itemCounts.getOrDefault(level.getId(), 0L).intValue());
            level.setCustomerCount(customerCounts.getOrDefault(level.getId(), 0L).intValue());
        }
        return levels;
    }

    public NurseLevel addLevel(LevelRequest req) {
        if (req == null || !StringUtils.hasText(req.getLevelName())) {
            throw new BusinessException(400, "护理级别名称不能为空");
        }
        Integer status = req.getLevelStatus() == null ? 1 : req.getLevelStatus();
        validateStatus(status, "护理级别状态");
        String name = req.getLevelName().trim();
        Long count = nurseLevelMapper.selectCount(new LambdaQueryWrapper<NurseLevel>()
                .eq(NurseLevel::getLevelName, name)
                .and(w -> w.isNull(NurseLevel::getIsDeleted).or().eq(NurseLevel::getIsDeleted, 0)));
        if (count != null && count > 0) {
            throw new BusinessException(400, "护理级别名称已存在");
        }
        NurseLevel level = new NurseLevel();
        level.setLevelName(name);
        level.setLevelStatus(status);
        level.setIsDeleted(0);
        nurseLevelMapper.insert(level);
        return level;
    }

    public NurseLevel updateLevelStatus(Integer id, Integer status) {
        validateStatus(status, "护理级别状态");
        NurseLevel level = getActiveLevel(id);
        level.setLevelStatus(status);
        nurseLevelMapper.updateById(level);
        return level;
    }

    public NurseLevel getActiveLevel(Integer id) {
        if (id == null) {
            throw new BusinessException(400, "护理级别ID不能为空");
        }
        NurseLevel level = nurseLevelMapper.selectById(id);
        if (level == null || !active(level.getIsDeleted())) {
            throw new BusinessException(404, "护理级别不存在");
        }
        return level;
    }

    public List<NurseContent> getLevelItems(Integer levelId) {
        getActiveLevel(levelId);
        List<Integer> itemIds = nurseLevelItemMapper.selectList(new LambdaQueryWrapper<NurseLevelItem>()
                        .eq(NurseLevelItem::getLevelId, levelId))
                .stream().map(NurseLevelItem::getItemId).collect(Collectors.toList());
        if (itemIds.isEmpty()) {
            return new ArrayList<>();
        }
        List<NurseContent> items = nurseContentMapper.selectBatchIds(itemIds);
        return items.stream()
                .filter(i -> active(i.getIsDeleted()) && Integer.valueOf(1).equals(i.getStatus()))
                .sorted((a, b) -> Integer.compare(a.getId(), b.getId()))
                .collect(Collectors.toList());
    }

    public List<NurseContent> getAvailableLevelItems(Integer levelId, String name) {
        getActiveLevel(levelId);
        Set<Integer> configured = nurseLevelItemMapper.selectList(new LambdaQueryWrapper<NurseLevelItem>()
                        .eq(NurseLevelItem::getLevelId, levelId))
                .stream().map(NurseLevelItem::getItemId).collect(Collectors.toSet());
        LambdaQueryWrapper<NurseContent> lw = enabledItemQuery(name);
        if (!configured.isEmpty()) {
            lw.notIn(NurseContent::getId, configured);
        }
        lw.orderByAsc(NurseContent::getId);
        return nurseContentMapper.selectList(lw);
    }

    public List<NurseContent> addLevelItems(Integer levelId, Collection<Integer> itemIds) {
        getActiveLevel(levelId);
        if (itemIds == null || itemIds.isEmpty()) {
            throw new BusinessException(400, "请选择要添加的护理项目");
        }
        Set<Integer> configured = nurseLevelItemMapper.selectList(new LambdaQueryWrapper<NurseLevelItem>()
                        .eq(NurseLevelItem::getLevelId, levelId))
                .stream().map(NurseLevelItem::getItemId).collect(Collectors.toSet());
        for (Integer itemId : new HashSet<>(itemIds)) {
            if (itemId == null) {
                continue;
            }
            NurseContent item = nurseContentMapper.selectById(itemId);
            if (item == null || !active(item.getIsDeleted()) || !Integer.valueOf(1).equals(item.getStatus())) {
                throw new BusinessException(400, "护理项目不存在或已停用，无法配置");
            }
            if (!configured.contains(itemId)) {
                NurseLevelItem relation = new NurseLevelItem();
                relation.setLevelId(levelId);
                relation.setItemId(itemId);
                nurseLevelItemMapper.insert(relation);
                configured.add(itemId);
            }
        }
        return getLevelItems(levelId);
    }

    public List<NurseContent> removeLevelItem(Integer levelId, Integer itemId) {
        getActiveLevel(levelId);
        // 只移除级别与项目的配置关系，不影响客户已购买的护理项目
        nurseLevelItemMapper.delete(new LambdaQueryWrapper<NurseLevelItem>()
                .eq(NurseLevelItem::getLevelId, levelId)
                .eq(NurseLevelItem::getItemId, itemId));
        return getLevelItems(levelId);
    }

    // ===================== 护理项目 =====================

    private LambdaQueryWrapper<NurseContent> enabledItemQuery(String name) {
        LambdaQueryWrapper<NurseContent> lw = new LambdaQueryWrapper<NurseContent>()
                .and(w -> w.isNull(NurseContent::getIsDeleted).or().eq(NurseContent::getIsDeleted, 0))
                .eq(NurseContent::getStatus, 1);
        if (StringUtils.hasText(name)) {
            lw.like(NurseContent::getNursingName, name.trim());
        }
        return lw;
    }

    public List<NurseContent> listNurseItems(Integer status, String name) {
        LambdaQueryWrapper<NurseContent> lw = new LambdaQueryWrapper<NurseContent>()
                .and(w -> w.isNull(NurseContent::getIsDeleted).or().eq(NurseContent::getIsDeleted, 0));
        if (status == null) {
            lw.eq(NurseContent::getStatus, 1);
        } else if (status == 1 || status == 2) {
            lw.eq(NurseContent::getStatus, status);
        }
        if (StringUtils.hasText(name)) {
            lw.like(NurseContent::getNursingName, name.trim());
        }
        lw.orderByAsc(NurseContent::getId);
        return nurseContentMapper.selectList(lw);
    }

    public NurseContent addNurseItem(NurseContent req) {
        validateNurseItem(req);
        Long count = nurseContentMapper.selectCount(new LambdaQueryWrapper<NurseContent>()
                .eq(NurseContent::getSerialNumber, req.getSerialNumber().trim())
                .and(w -> w.isNull(NurseContent::getIsDeleted).or().eq(NurseContent::getIsDeleted, 0)));
        if (count != null && count > 0) {
            throw new BusinessException(400, "护理项目编号已存在");
        }
        NurseContent item = new NurseContent();
        copyNurseItem(req, item);
        item.setIsDeleted(0);
        nurseContentMapper.insert(item);
        return item;
    }

    public NurseContent updateNurseItem(Integer id, NurseContent req) {
        NurseContent existing = getActiveNurseItem(id);
        validateNurseItem(req);
        Long count = nurseContentMapper.selectCount(new LambdaQueryWrapper<NurseContent>()
                .eq(NurseContent::getSerialNumber, req.getSerialNumber().trim())
                .ne(NurseContent::getId, id)
                .and(w -> w.isNull(NurseContent::getIsDeleted).or().eq(NurseContent::getIsDeleted, 0)));
        if (count != null && count > 0) {
            throw new BusinessException(400, "护理项目编号已存在");
        }
        copyNurseItem(req, existing);
        nurseContentMapper.updateById(existing);
        if (Integer.valueOf(2).equals(req.getStatus())) {
            // 停用时直接剔除护理级别项目配置列表中的对应记录
            nurseLevelItemMapper.delete(new LambdaQueryWrapper<NurseLevelItem>()
                    .eq(NurseLevelItem::getItemId, id));
        }
        return existing;
    }

    public void deleteNurseItem(Integer id) {
        NurseContent existing = getActiveNurseItem(id);
        existing.setIsDeleted(1);
        nurseContentMapper.updateById(existing);
        // 逻辑删除项目时同步剔除护理级别配置，但不影响客户已有的护理项目
        nurseLevelItemMapper.delete(new LambdaQueryWrapper<NurseLevelItem>()
                .eq(NurseLevelItem::getItemId, id));
    }

    private NurseContent getActiveNurseItem(Integer id) {
        if (id == null) {
            throw new BusinessException(400, "护理项目ID不能为空");
        }
        NurseContent item = nurseContentMapper.selectById(id);
        if (item == null || !active(item.getIsDeleted())) {
            throw new BusinessException(404, "护理项目不存在或已删除");
        }
        return item;
    }

    private void validateNurseItem(NurseContent req) {
        if (req == null) {
            throw new BusinessException(400, "护理项目信息不能为空");
        }
        if (!StringUtils.hasText(req.getSerialNumber())) {
            throw new BusinessException(400, "护理项目编号不能为空");
        }
        if (!StringUtils.hasText(req.getNursingName())) {
            throw new BusinessException(400, "护理项目名称不能为空");
        }
        if (!StringUtils.hasText(req.getServicePrice())) {
            throw new BusinessException(400, "护理项目价格不能为空");
        }
        validateStatus(req.getStatus(), "护理项目状态");
    }

    private void validateStatus(Integer status, String fieldName) {
        if (status == null || (status != 1 && status != 2)) {
            throw new BusinessException(400, fieldName + "只能为1（启用）或2（停用）");
        }
    }

    private void copyNurseItem(NurseContent source, NurseContent target) {
        target.setSerialNumber(source.getSerialNumber().trim());
        target.setNursingName(source.getNursingName().trim());
        target.setServicePrice(source.getServicePrice().trim());
        target.setMessage(source.getMessage());
        target.setStatus(source.getStatus());
        target.setExecutionCycle(source.getExecutionCycle());
        target.setExecutionTimes(source.getExecutionTimes());
    }

    // ===================== 客户护理设置 =====================

    public Map<String, Object> getCustomerNurseInfo(Integer customerId) {
        Customer customer = customerService.getCustomerDetail(customerId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("customer", customer);
        result.put("level", customer.getLevelId() == null ? null : nurseLevelMapper.selectById(customer.getLevelId()));
        result.put("items", getCustomerNurseItems(customerId));
        return result;
    }

    public Map<String, Object> setCustomerLevel(Integer customerId, Integer levelId) {
        if (levelId == null) {
            throw new BusinessException(400, "请选择护理级别");
        }
        Customer customer = customerService.getActiveCustomer(customerId);
        if (customer.getLevelId() != null) {
            throw new BusinessException(400, "该客户已设置护理级别，如需更改请先移除当前护理级别");
        }
        NurseLevel level = nurseLevelMapper.selectById(levelId);
        if (level == null || !active(level.getIsDeleted()) || !Integer.valueOf(1).equals(level.getLevelStatus())) {
            throw new BusinessException(400, "护理级别不存在或已停用");
        }
        customerMapper.update(null, new LambdaUpdateWrapper<Customer>()
                .eq(Customer::getId, customerId)
                .set(Customer::getLevelId, levelId));
        return getCustomerNurseInfo(customerId);
    }

    @Transactional
    public Map<String, Object> removeCustomerLevel(Integer customerId) {
        Customer customer = customerService.getActiveCustomer(customerId);
        Integer oldLevelId = customer.getLevelId();
        if (oldLevelId == null) {
            throw new BusinessException(400, "该客户没有护理级别，无需移除");
        }
        customerMapper.update(null, new LambdaUpdateWrapper<Customer>()
                .eq(Customer::getId, customerId)
                .set(Customer::getLevelId, null));
        customerNurseItemMapper.update(null, new LambdaUpdateWrapper<CustomerNurseItem>()
                .eq(CustomerNurseItem::getCustomerId, customerId)
                .eq(CustomerNurseItem::getLevelId, oldLevelId)
                .and(w -> w.isNull(CustomerNurseItem::getIsDeleted).or().eq(CustomerNurseItem::getIsDeleted, 0))
                .set(CustomerNurseItem::getIsDeleted, 1));
        return getCustomerNurseInfo(customerId);
    }

    @Transactional
    public List<CustomerNurseItem> addCustomerLevelItems(Integer customerId, PurchaseRequest request) {
        Customer customer = customerService.getActiveCustomer(customerId);
        if (customer.getLevelId() == null) {
            throw new BusinessException(400, "请先为该客户设置护理级别");
        }
        if (request == null || request.getItems() == null || request.getItems().isEmpty()) {
            throw new BusinessException(400, "请选择要添加的护理项目");
        }
        Set<Integer> configuredIds = nurseLevelItemMapper.selectList(new LambdaQueryWrapper<NurseLevelItem>()
                        .eq(NurseLevelItem::getLevelId, customer.getLevelId()))
                .stream().map(NurseLevelItem::getItemId).collect(Collectors.toSet());
        Set<Integer> handled = new HashSet<>();
        for (PurchaseItem req : request.getItems()) {
            if (req == null || req.getItemId() == null) {
                throw new BusinessException(400, "护理项目不能为空");
            }
            if (!handled.add(req.getItemId())) {
                throw new BusinessException(400, "同一护理项目不能重复添加");
            }
            if (!configuredIds.contains(req.getItemId())) {
                throw new BusinessException(400, "所选的护理项目不属于当前护理级别");
            }
            NurseContent item = nurseContentMapper.selectById(req.getItemId());
            if (item == null || !active(item.getIsDeleted()) || !Integer.valueOf(1).equals(item.getStatus())) {
                throw new BusinessException(400, "护理项目不存在或已停用");
            }
            LocalDate buyTime = req.getBuyTime() == null ? LocalDate.now() : req.getBuyTime();
            LocalDate maturityTime = req.getMaturityTime() == null ? buyTime.plusMonths(3) : req.getMaturityTime();
            int number = req.getNurseNumber() == null ? 1 : req.getNurseNumber();
            if (number <= 0) {
                throw new BusinessException(400, "购买数量必须大于0");
            }
            if (maturityTime.isBefore(buyTime)) {
                throw new BusinessException(400, "服务到期日期不能早于购买日期");
            }
            CustomerNurseItem existing = customerNurseItemMapper.selectOne(new LambdaQueryWrapper<CustomerNurseItem>()
                    .eq(CustomerNurseItem::getCustomerId, customerId)
                    .eq(CustomerNurseItem::getItemId, req.getItemId())
                    .eq(CustomerNurseItem::getLevelId, customer.getLevelId())
                    .and(w -> w.isNull(CustomerNurseItem::getIsDeleted).or().eq(CustomerNurseItem::getIsDeleted, 0))
                    .orderByAsc(CustomerNurseItem::getId)
                    .last("limit 1"));
            if (existing != null) {
                existing.setNurseNumber((existing.getNurseNumber() == null ? 0 : existing.getNurseNumber()) + number);
                existing.setMaturityTime(maturityTime);
                customerNurseItemMapper.updateById(existing);
            } else {
                CustomerNurseItem itemRecord = new CustomerNurseItem();
                itemRecord.setItemId(req.getItemId());
                itemRecord.setCustomerId(customerId);
                itemRecord.setLevelId(customer.getLevelId());
                itemRecord.setNurseNumber(number);
                itemRecord.setIsDeleted(0);
                itemRecord.setBuyTime(buyTime);
                itemRecord.setMaturityTime(maturityTime);
                customerNurseItemMapper.insert(itemRecord);
            }
        }
        return getCustomerNurseItems(customerId);
    }

    // ===================== 客户护理项目 / 服务关注 =====================

    public List<CustomerNurseItem> getCustomerNurseItems(Integer customerId) {
        List<CustomerNurseItem> items = customerNurseItemMapper.selectList(new LambdaQueryWrapper<CustomerNurseItem>()
                .eq(CustomerNurseItem::getCustomerId, customerId)
                .and(w -> w.isNull(CustomerNurseItem::getIsDeleted).or().eq(CustomerNurseItem::getIsDeleted, 0))
                .orderByAsc(CustomerNurseItem::getId));
        enrichCustomerNurseItems(items);
        return items;
    }

    public void enrichCustomerNurseItems(List<CustomerNurseItem> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        Set<Integer> itemIds = items.stream().map(CustomerNurseItem::getItemId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Integer, NurseContent> itemMap = new HashMap<>();
        if (!itemIds.isEmpty()) {
            for (NurseContent content : nurseContentMapper.selectBatchIds(itemIds)) {
                itemMap.put(content.getId(), content);
            }
        }
        LocalDate today = LocalDate.now();
        for (CustomerNurseItem record : items) {
            NurseContent content = itemMap.get(record.getItemId());
            if (content != null) {
                record.setItemName(content.getNursingName());
                record.setSerialNumber(content.getSerialNumber());
                record.setServicePrice(content.getServicePrice());
                record.setExecutionCycle(content.getExecutionCycle());
                record.setExecutionTimes(content.getExecutionTimes());
                record.setItemMessage(content.getMessage());
                record.setItemStatus(content.getStatus());
            }
            boolean expired = record.getMaturityTime() != null && record.getMaturityTime().isBefore(today);
            boolean arrears = record.getNurseNumber() == null || record.getNurseNumber() <= 0;
            record.setExpired(expired);
            record.setNotExpired(!expired);
            record.setArrears(arrears);
            record.setQuantityNormal(!arrears);
            List<String> statusList = new ArrayList<>();
            statusList.add(expired ? "到期" : "未到期");
            statusList.add(arrears ? "欠费" : "数量正常");
            record.setStatusList(statusList);
        }
    }

    public CustomerNurseItem renewCustomerNurseItem(Integer id, RenewRequest req) {
        if (req == null || req.getAddNumber() == null || req.getAddNumber() <= 0) {
            throw new BusinessException(400, "续费新增数量必须大于0");
        }
        if (req.getMaturityTime() == null) {
            throw new BusinessException(400, "请选择服务到期时间");
        }
        CustomerNurseItem existing = getActiveCustomerNurseItem(id);
        existing.setNurseNumber((existing.getNurseNumber() == null ? 0 : existing.getNurseNumber()) + req.getAddNumber());
        existing.setMaturityTime(req.getMaturityTime());
        customerNurseItemMapper.updateById(existing);
        List<CustomerNurseItem> single = new ArrayList<>();
        single.add(existing);
        enrichCustomerNurseItems(single);
        return existing;
    }

    public void removeCustomerNurseItem(Integer id) {
        CustomerNurseItem existing = getActiveCustomerNurseItem(id);
        existing.setIsDeleted(1);
        customerNurseItemMapper.updateById(existing);
    }

    private CustomerNurseItem getActiveCustomerNurseItem(Integer id) {
        if (id == null) {
            throw new BusinessException(400, "客户护理项目ID不能为空");
        }
        CustomerNurseItem item = customerNurseItemMapper.selectById(id);
        if (item == null || !active(item.getIsDeleted())) {
            throw new BusinessException(404, "客户护理项目不存在或已移除");
        }
        return item;
    }

    public List<NurseContent> getAvailableItemsForCustomer(Integer customerId, String name) {
        customerService.getActiveCustomer(customerId);
        Set<Integer> owned = customerNurseItemMapper.selectList(new LambdaQueryWrapper<CustomerNurseItem>()
                        .eq(CustomerNurseItem::getCustomerId, customerId)
                        .and(w -> w.isNull(CustomerNurseItem::getIsDeleted).or().eq(CustomerNurseItem::getIsDeleted, 0)))
                .stream().map(CustomerNurseItem::getItemId).collect(Collectors.toSet());
        LambdaQueryWrapper<NurseContent> lw = enabledItemQuery(name);
        if (!owned.isEmpty()) {
            lw.notIn(NurseContent::getId, owned);
        }
        lw.orderByAsc(NurseContent::getId);
        return nurseContentMapper.selectList(lw);
    }

    @Transactional
    public List<CustomerNurseItem> purchaseItems(Integer customerId, PurchaseRequest request) {
        customerService.getActiveCustomer(customerId);
        if (request == null || request.getItems() == null || request.getItems().isEmpty()) {
            throw new BusinessException(400, "请选择要购买的护理项目");
        }
        Set<Integer> owned = customerNurseItemMapper.selectList(new LambdaQueryWrapper<CustomerNurseItem>()
                        .eq(CustomerNurseItem::getCustomerId, customerId)
                        .and(w -> w.isNull(CustomerNurseItem::getIsDeleted).or().eq(CustomerNurseItem::getIsDeleted, 0)))
                .stream().map(CustomerNurseItem::getItemId).collect(Collectors.toSet());
        LocalDate today = LocalDate.now();
        for (PurchaseItem req : request.getItems()) {
            if (req == null || req.getItemId() == null) {
                throw new BusinessException(400, "护理项目不能为空");
            }
            if (owned.contains(req.getItemId())) {
                throw new BusinessException(400, "该客户已拥有此护理项目，不能重复购买");
            }
            NurseContent item = nurseContentMapper.selectById(req.getItemId());
            if (item == null || !active(item.getIsDeleted()) || !Integer.valueOf(1).equals(item.getStatus())) {
                throw new BusinessException(400, "护理项目不存在或已停用");
            }
            int number = req.getNurseNumber() == null ? 1 : req.getNurseNumber();
            if (number <= 0) {
                throw new BusinessException(400, "购买数量必须大于0");
            }
            LocalDate maturity = req.getMaturityTime() == null ? today : req.getMaturityTime();
            if (maturity.isBefore(today)) {
                throw new BusinessException(400, "服务到期时间不能早于当前日期");
            }
            CustomerNurseItem record = new CustomerNurseItem();
            record.setItemId(req.getItemId());
            record.setCustomerId(customerId);
            record.setLevelId(null);
            record.setNurseNumber(number);
            record.setIsDeleted(0);
            record.setBuyTime(today);
            record.setMaturityTime(maturity);
            customerNurseItemMapper.insert(record);
            owned.add(req.getItemId());
        }
        return getCustomerNurseItems(customerId);
    }

    // ===================== 护理记录 =====================

    public List<NurseRecord> listNurseRecords(String customerName, Integer customerId) {
        LambdaQueryWrapper<NurseRecord> lw = new LambdaQueryWrapper<NurseRecord>()
                .eq(NurseRecord::getIsDeleted, 0);
        if (customerId != null) {
            lw.eq(NurseRecord::getCustomerId, customerId);
        }
        if (StringUtils.hasText(customerName)) {
            List<Integer> customerIds = customerMapper.selectList(new LambdaQueryWrapper<Customer>()
                            .eq(Customer::getIsDeleted, 0)
                            .like(Customer::getCustomerName, customerName.trim()))
                    .stream().map(Customer::getId).collect(Collectors.toList());
            if (customerIds.isEmpty()) {
                return new ArrayList<>();
            }
            lw.in(NurseRecord::getCustomerId, customerIds);
        }
        lw.orderByDesc(NurseRecord::getNursingTime).orderByDesc(NurseRecord::getId);
        List<NurseRecord> records = nurseRecordMapper.selectList(lw);
        enrichNurseRecords(records);
        return records;
    }

    public void deleteNurseRecord(Integer id) {
        if (id == null) {
            throw new BusinessException(400, "护理记录ID不能为空");
        }
        NurseRecord record = nurseRecordMapper.selectById(id);
        if (record == null || record.getIsDeleted() == null || record.getIsDeleted() != 0) {
            throw new BusinessException(404, "护理记录不存在或已移除");
        }
        record.setIsDeleted(1);
        nurseRecordMapper.updateById(record);
    }

    public void enrichNurseRecords(List<NurseRecord> records) {
        if (records == null || records.isEmpty()) {
            return;
        }
        Set<Integer> customerIds = records.stream().map(NurseRecord::getCustomerId).filter(Objects::nonNull).collect(Collectors.toSet());
        Set<Integer> itemIds = records.stream().map(NurseRecord::getItemId).filter(Objects::nonNull).collect(Collectors.toSet());
        Set<Integer> userIds = records.stream().map(NurseRecord::getUserId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Integer, Customer> customerMap = new HashMap<>();
        if (!customerIds.isEmpty()) {
            for (Customer c : customerMapper.selectBatchIds(customerIds)) {
                customerMap.put(c.getId(), c);
            }
        }
        Map<Integer, NurseContent> itemMap = new HashMap<>();
        if (!itemIds.isEmpty()) {
            for (NurseContent i : nurseContentMapper.selectBatchIds(itemIds)) {
                itemMap.put(i.getId(), i);
            }
        }
        Map<Integer, User> userMap = new HashMap<>();
        if (!userIds.isEmpty()) {
            for (User u : userMapper.selectBatchIds(userIds)) {
                userMap.put(u.getId(), u);
            }
        }
        for (NurseRecord record : records) {
            Customer c = customerMap.get(record.getCustomerId());
            record.setCustomerName(c == null ? null : c.getCustomerName());
            NurseContent item = itemMap.get(record.getItemId());
            record.setItemName(item == null ? null : item.getNursingName());
            User u = userMap.get(record.getUserId());
            record.setUserName(u == null ? null : u.getNickname());
        }
    }
}
