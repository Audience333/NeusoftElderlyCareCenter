package com.neusoft.elderlycare.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.neusoft.elderlycare.common.BusinessException;
import com.neusoft.elderlycare.entity.Bed;
import com.neusoft.elderlycare.entity.BedDetails;
import com.neusoft.elderlycare.entity.Customer;
import com.neusoft.elderlycare.entity.Room;
import com.neusoft.elderlycare.mapper.BedDetailsMapper;
import com.neusoft.elderlycare.mapper.BedMapper;
import com.neusoft.elderlycare.mapper.CustomerMapper;
import com.neusoft.elderlycare.mapper.RoomMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class BedService {

    private final BedMapper bedMapper;
    private final RoomMapper roomMapper;
    private final BedDetailsMapper bedDetailsMapper;
    private final CustomerMapper customerMapper;
    private final CustomerService customerService;
    private final BedOpsService bedOpsService;

    public BedService(BedMapper bedMapper, RoomMapper roomMapper, BedDetailsMapper bedDetailsMapper,
                      CustomerMapper customerMapper, CustomerService customerService, BedOpsService bedOpsService) {
        this.bedMapper = bedMapper;
        this.roomMapper = roomMapper;
        this.bedDetailsMapper = bedDetailsMapper;
        this.customerMapper = customerMapper;
        this.customerService = customerService;
        this.bedOpsService = bedOpsService;
    }

    /**
     * 床位示意图：统计总床位及空闲/有人/外出数量，并返回指定楼层的房间与床位
     */
    public Map<String, Object> getBedMap(String floor) {
        List<Bed> allBeds = bedMapper.selectList(new LambdaQueryWrapper<Bed>().orderByAsc(Bed::getRoomNo).orderByAsc(Bed::getBedNo));
        List<Room> allRooms = roomMapper.selectList(new LambdaQueryWrapper<Room>().orderByAsc(Room::getId));
        List<Customer> activeCustomers = customerMapper.selectList(new LambdaQueryWrapper<Customer>()
                .eq(Customer::getIsDeleted, 0));
        Map<Integer, Customer> occupantByBed = new HashMap<>();
        for (Customer c : activeCustomers) {
            if (c.getBedId() != null) {
                occupantByBed.putIfAbsent(c.getBedId(), c);
            }
        }
        int free = 0, occupied = 0, out = 0, maintenance = 0, cleaning = 0, disabled = 0;
        Map<Integer, Room> roomByNo = new HashMap<>();
        for (Room room : allRooms) {
            roomByNo.put(room.getRoomNo(), room);
        }
        Map<Integer, String> bedTypeNames = new HashMap<>();
        try {
            for (Map<String, Object> t : jdbcTypeRows()) {
                bedTypeNames.put(((Number) t.get("id")).intValue(), String.valueOf(t.get("typeName")));
            }
        } catch (Exception ignored) {
        }
        for (Bed bed : allBeds) {
            String service = bed.getServiceStatus() == null ? "NORMAL" : bed.getServiceStatus();
            boolean normal = "NORMAL".equals(service) && (bed.getIsActive() == null || bed.getIsActive() == 1);
            if ("CLEANING".equals(service) || "DISINFECTING".equals(service)) cleaning++;
            else if ("FAULT_PENDING".equals(service) || "MAINTENANCE".equals(service)) maintenance++;
            else if ("DISABLED".equals(service) || "SCRAPPED".equals(service) || (bed.getIsActive() != null && bed.getIsActive() == 0)) disabled++;
            if (Integer.valueOf(1).equals(bed.getBedStatus()) && normal) {
                free++;
            } else if (Integer.valueOf(2).equals(bed.getBedStatus())) {
                occupied++;
            } else if (Integer.valueOf(3).equals(bed.getBedStatus())) {
                out++;
            }
            Room room = roomByNo.get(bed.getRoomNo());
            if (room != null) {
                bed.setRoomType(room.getRoomType());
                bed.setRoomIsolationLevel(room.getIsolationLevel());
                bed.setRoomHasNegativePressure(room.getHasNegativePressure());
                bed.setRoomFloor(room.getRoomFloor());
                bed.setRoomStatus(room.getRoomStatus());
            }
            bed.setBedTypeName(bedTypeNames.getOrDefault(bed.getBedTypeId(), "标准护理床"));
            Customer occupant = occupantByBed.get(bed.getId());
            if (occupant != null) {
                bed.setCustomerName(occupant.getCustomerName());
                bed.setCustomerId(occupant.getId());
            }
        }
        List<String> floors = new ArrayList<>(new LinkedHashSet<>(allRooms.stream().map(Room::getRoomFloor).collect(Collectors.toList())));
        String currentFloor = floor;
        if (!StringUtils.hasText(currentFloor) || !floors.contains(currentFloor)) {
            currentFloor = floors.isEmpty() ? "" : floors.get(0);
        }
        Map<Integer, List<Bed>> bedsByRoom = allBeds.stream().collect(Collectors.groupingBy(Bed::getRoomNo, LinkedHashMap::new, Collectors.toList()));
        List<Map<String, Object>> rooms = new ArrayList<>();
        for (Room room : allRooms) {
            if (!Objects.equals(room.getRoomFloor(), currentFloor)) {
                continue;
            }
            Map<String, Object> roomVo = new LinkedHashMap<>();
            roomVo.put("id", room.getId());
            roomVo.put("roomFloor", room.getRoomFloor());
            roomVo.put("roomNo", room.getRoomNo());
            roomVo.put("roomType", room.getRoomType());
            roomVo.put("capacity", room.getCapacity());
            roomVo.put("isolationLevel", room.getIsolationLevel());
            roomVo.put("hasNegativePressure", room.getHasNegativePressure());
            roomVo.put("careZone", room.getCareZone());
            roomVo.put("roomStatus", room.getRoomStatus());
            roomVo.put("beds", bedsByRoom.getOrDefault(room.getRoomNo(), List.of()));
            rooms.add(roomVo);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", allBeds.size());
        result.put("free", free);
        result.put("occupied", occupied);
        result.put("out", out);
        result.put("maintenance", maintenance);
        result.put("cleaning", cleaning);
        result.put("disabled", disabled);
        result.put("floors", floors);
        result.put("currentFloor", currentFloor);
        result.put("rooms", rooms);
        return result;
    }

    /**
     * 所有楼层的房间号（按楼层分组，供下拉框分组选择）
     */
    public List<Map<String, Object>> listRoomsGrouped() {
        List<Room> rooms = roomMapper.selectList(new LambdaQueryWrapper<Room>().orderByAsc(Room::getId));
        Map<String, List<Room>> grouped = new LinkedHashMap<>();
        for (Room room : rooms) {
            grouped.computeIfAbsent(room.getRoomFloor(), k -> new ArrayList<>()).add(room);
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map.Entry<String, List<Room>> entry : grouped.entrySet()) {
            Map<String, Object> group = new LinkedHashMap<>();
            group.put("roomFloor", entry.getKey());
            group.put("rooms", entry.getValue());
            result.add(group);
        }
        return result;
    }

    /**
     * 查询指定房间内的空闲床位
     */
    public List<Bed> listVacantBeds(Integer roomNo) {
        if (roomNo == null) {
            throw new BusinessException(400, "房间号不能为空");
        }
        return bedMapper.selectList(new LambdaQueryWrapper<Bed>()
                .eq(Bed::getRoomNo, roomNo)
                .eq(Bed::getBedStatus, 1)
                .eq(Bed::getServiceStatus, "NORMAL")
                .eq(Bed::getIsActive, 1)
                .orderByAsc(Bed::getBedNo));
    }

    /**
     * 床位使用详情列表。status：using-正在使用（默认）；history-使用历史；all-全部
     */
    public List<BedDetails> listBedDetails(String customerName, LocalDate startDate, String status) {
        LambdaQueryWrapper<BedDetails> lw = new LambdaQueryWrapper<>();
        String st = StringUtils.hasText(status) ? status.trim() : "using";
        switch (st) {
            case "using", "0" -> lw.eq(BedDetails::getIsDeleted, 0);
            case "history", "1" -> lw.eq(BedDetails::getIsDeleted, 1);
            case "all" -> {
            }
            default -> throw new BusinessException(400, "未知的床位使用状态");
        }
        if (startDate != null) {
            lw.eq(BedDetails::getStartDate, startDate);
        }
        if (StringUtils.hasText(customerName)) {
            List<Integer> customerIds = customerMapper.selectList(new LambdaQueryWrapper<Customer>()
                            .like(Customer::getCustomerName, customerName.trim()))
                    .stream().map(Customer::getId).collect(Collectors.toList());
            if (customerIds.isEmpty()) {
                return List.of();
            }
            lw.in(BedDetails::getCustomerId, customerIds);
        }
        lw.orderByDesc(BedDetails::getStartDate).orderByDesc(BedDetails::getId);
        List<BedDetails> list = bedDetailsMapper.selectList(lw);
        enrichBedDetails(list);
        return list;
    }

    /**
     * 修改床位使用详情的结束时间（只允许修改 end_date）
     */
    public BedDetails updateBedDetailsEndDate(Integer id, LocalDate endDate) {
        if (endDate == null) {
            throw new BusinessException(400, "床位使用结束时间不能为空");
        }
        BedDetails details = bedDetailsMapper.selectById(id);
        if (details == null) {
            throw new BusinessException(404, "床位使用详情不存在");
        }
        if (details.getStartDate() != null && endDate.isBefore(details.getStartDate())) {
            throw new BusinessException(400, "床位使用结束时间不能早于开始时间");
        }
        details.setEndDate(endDate);
        bedDetailsMapper.updateById(details);
        List<BedDetails> single = new ArrayList<>();
        single.add(details);
        enrichBedDetails(single);
        return details;
    }

    /**
     * 床位调换：仅限当天办理，只能调换到空闲床位
     */
    @Transactional
    public BedDetails swapBed(Integer customerId, Integer newBedId) {
        if (customerId == null || newBedId == null) {
            throw new BusinessException(400, "客户和床位不能为空");
        }
        Customer customer = customerService.getActiveCustomer(customerId);
        Bed newBed = bedMapper.selectById(newBedId);
        if (newBed == null) {
            throw new BusinessException(400, "新床位不存在");
        }
        if (!bedOpsService.isAvailable(newBed)) {
            throw new BusinessException(400, "只能调换到空闲可用（非维修、非消毒、非停用）的床位");
        }
        if (Objects.equals(customer.getBedId(), newBedId)) {
            throw new BusinessException(400, "新床位不能与当前床位相同");
        }
        LocalDate today = LocalDate.now();
        Bed oldBed = customer.getBedId() == null ? null : bedMapper.selectById(customer.getBedId());

        List<BedDetails> activeDetails = customerService.getActiveBedDetails(customerId);
        for (BedDetails d : activeDetails) {
            d.setIsDeleted(1);
            d.setEndDate(today);
            bedDetailsMapper.updateById(d);
        }
        if (oldBed != null) {
            bedOpsService.releaseBedAfterLeaving(oldBed.getId(), false, "床位调换释放旧床位");
        }
        newBed.setBedStatus(2);
        bedMapper.updateById(newBed);

        BedDetails details = new BedDetails();
        details.setStartDate(today);
        details.setEndDate(customer.getExpirationDate());
        details.setBedDetails("606#" + newBed.getBedNo());
        details.setCustomerId(customerId);
        details.setBedId(newBedId);
        details.setIsDeleted(0);
        bedDetailsMapper.insert(details);

        LambdaUpdateWrapper<Customer> update = new LambdaUpdateWrapper<Customer>()
                .eq(Customer::getId, customerId)
                .set(Customer::getRoomNo, String.valueOf(newBed.getRoomNo()))
                .set(Customer::getBedId, newBedId)
                .set(Customer::getBuildingNo, "606");
        customerMapper.update(null, update);

        List<BedDetails> single = new ArrayList<>();
        single.add(details);
        enrichBedDetails(single);
        return details;
    }

    private List<Map<String, Object>> jdbcTypeRows() {
        // 通过 JdbcTemplate 查询床位类型名称，避免床位实体与类型实体耦合
        return jdbcTemplateFacade.queryForList("SELECT id, type_name AS typeName FROM bed_type WHERE is_deleted = 0");
    }

    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplateFacade;

    public void enrichBedDetails(List<BedDetails> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        Set<Integer> customerIds = list.stream().map(BedDetails::getCustomerId).filter(Objects::nonNull).collect(Collectors.toSet());
        Set<Integer> bedIds = list.stream().map(BedDetails::getBedId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Integer, Customer> customerMap = new HashMap<>();
        if (!customerIds.isEmpty()) {
            for (Customer c : customerMapper.selectBatchIds(customerIds)) {
                customerMap.put(c.getId(), c);
            }
        }
        Map<Integer, Bed> bedMap = new HashMap<>();
        if (!bedIds.isEmpty()) {
            for (Bed b : bedMapper.selectBatchIds(bedIds)) {
                bedMap.put(b.getId(), b);
            }
        }
        for (BedDetails d : list) {
            Customer c = customerMap.get(d.getCustomerId());
            if (c != null) {
                d.setCustomerName(c.getCustomerName());
                d.setCustomerPhone(c.getContactTel());
            }
            Bed b = bedMap.get(d.getBedId());
            if (b != null) {
                d.setBedNo(b.getBedNo());
                d.setRoomNo(b.getRoomNo());
            }
        }
    }
}
