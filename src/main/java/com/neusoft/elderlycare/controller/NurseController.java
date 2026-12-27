package com.neusoft.elderlycare.controller;

import com.neusoft.elderlycare.common.Result;
import com.neusoft.elderlycare.dto.CustomerLevelRequest;
import com.neusoft.elderlycare.dto.IdListRequest;
import com.neusoft.elderlycare.dto.LevelRequest;
import com.neusoft.elderlycare.dto.PurchaseRequest;
import com.neusoft.elderlycare.dto.RenewRequest;
import com.neusoft.elderlycare.dto.StatusRequest;
import com.neusoft.elderlycare.entity.CustomerNurseItem;
import com.neusoft.elderlycare.entity.NurseContent;
import com.neusoft.elderlycare.entity.NurseLevel;
import com.neusoft.elderlycare.entity.NurseRecord;
import com.neusoft.elderlycare.service.NurseService;
import com.neusoft.elderlycare.util.UserContext;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 系统管理员：护理管理（护理级别、护理项目、客户护理设置、护理记录、服务关注）
 */
@RestController
@RequestMapping("/api/admin")
public class NurseController {

    private final NurseService nurseService;

    public NurseController(NurseService nurseService) {
        this.nurseService = nurseService;
    }

    // ===================== 护理级别 =====================

    @GetMapping("/nurse-levels")
    public Result<List<NurseLevel>> listLevels(@RequestParam(required = false) Integer status) {
        return Result.ok(nurseService.listLevels(status));
    }

    @PostMapping("/nurse-levels")
    public Result<NurseLevel> addLevel(@RequestBody LevelRequest request) {
        return Result.ok("护理级别添加成功", nurseService.addLevel(request));
    }

    @PutMapping("/nurse-levels/{id}/status")
    public Result<NurseLevel> updateLevelStatus(@PathVariable Integer id, @RequestBody StatusRequest request) {
        Integer status = request.getLevelStatus() != null ? request.getLevelStatus() : request.getStatus();
        return Result.ok("护理级别状态修改成功", nurseService.updateLevelStatus(id, status));
    }

    @GetMapping("/nurse-levels/{id}/items")
    public Result<List<NurseContent>> levelItems(@PathVariable Integer id) {
        return Result.ok(nurseService.getLevelItems(id));
    }

    @GetMapping("/nurse-levels/{id}/available-items")
    public Result<List<NurseContent>> availableLevelItems(@PathVariable Integer id,
                                                          @RequestParam(required = false) String name) {
        return Result.ok(nurseService.getAvailableLevelItems(id, name));
    }

    @PostMapping("/nurse-levels/{id}/items")
    public Result<List<NurseContent>> addLevelItems(@PathVariable Integer id, @RequestBody IdListRequest request) {
        return Result.ok("护理项目配置成功", nurseService.addLevelItems(id, request.getItemIds()));
    }

    @DeleteMapping("/nurse-levels/{id}/items/{itemId}")
    public Result<List<NurseContent>> removeLevelItem(@PathVariable Integer id, @PathVariable Integer itemId) {
        return Result.ok("护理项目已移除", nurseService.removeLevelItem(id, itemId));
    }

    // ===================== 护理项目 =====================

    @GetMapping("/nurse-items")
    public Result<List<NurseContent>> listNurseItems(@RequestParam(required = false) Integer status,
                                                     @RequestParam(required = false) String name) {
        return Result.ok(nurseService.listNurseItems(status, name));
    }

    @PostMapping("/nurse-items")
    public Result<NurseContent> addNurseItem(@RequestBody NurseContent request) {
        return Result.ok("护理项目添加成功", nurseService.addNurseItem(request));
    }

    @PutMapping("/nurse-items/{id}")
    public Result<NurseContent> updateNurseItem(@PathVariable Integer id, @RequestBody NurseContent request) {
        return Result.ok("护理项目修改成功", nurseService.updateNurseItem(id, request));
    }

    @DeleteMapping("/nurse-items/{id}")
    public Result<Void> deleteNurseItem(@PathVariable Integer id) {
        nurseService.deleteNurseItem(id);
        return Result.ok("护理项目删除成功", null);
    }

    // ===================== 客户护理设置 =====================

    @GetMapping("/customers/{id}/nurse-info")
    public Result<Map<String, Object>> customerNurseInfo(@PathVariable Integer id) {
        return Result.ok(nurseService.getCustomerNurseInfo(id));
    }

    @PutMapping("/customers/{id}/nurse-level")
    public Result<Map<String, Object>> setCustomerLevel(@PathVariable Integer id,
                                                        @RequestBody CustomerLevelRequest request) {
        return Result.ok("护理级别设置成功", nurseService.setCustomerLevel(id, request.getLevelId()));
    }

    @DeleteMapping("/customers/{id}/nurse-level")
    public Result<Map<String, Object>> removeCustomerLevel(@PathVariable Integer id) {
        return Result.ok("护理级别移除成功", nurseService.removeCustomerLevel(id));
    }

    @GetMapping("/customers/{id}/nurse-items")
    public Result<List<CustomerNurseItem>> customerNurseItems(@PathVariable Integer id) {
        return Result.ok(nurseService.getCustomerNurseItems(id));
    }

    @PostMapping("/customers/{id}/nurse-items")
    public Result<List<CustomerNurseItem>> addCustomerLevelItems(@PathVariable Integer id,
                                                                 @RequestBody PurchaseRequest request) {
        return Result.ok("护理项目添加成功", nurseService.addCustomerLevelItems(id, request));
    }

    @GetMapping("/customers/{id}/available-nurse-items")
    public Result<List<NurseContent>> availableItemsForCustomer(@PathVariable Integer id,
                                                                @RequestParam(required = false) String name) {
        return Result.ok(nurseService.getAvailableItemsForCustomer(id, name));
    }

    @PostMapping("/customers/{id}/purchase-items")
    public Result<List<CustomerNurseItem>> purchaseItems(@PathVariable Integer id,
                                                         @RequestBody PurchaseRequest request) {
        return Result.ok("护理项目购买成功", nurseService.purchaseItems(id, request));
    }

    @PutMapping("/customer-nurse-items/{id}/renew")
    public Result<CustomerNurseItem> renewCustomerNurseItem(@PathVariable Integer id,
                                                            @RequestBody RenewRequest request) {
        return Result.ok("续费成功，已生成待收款账单", nurseService.renewAndBill(id, request));
    }

    @DeleteMapping("/customer-nurse-items/{id}")
    public Result<Void> removeCustomerNurseItem(@PathVariable Integer id) {
        nurseService.removeCustomerNurseItem(id);
        return Result.ok("护理项目已移除", null);
    }

    // ===================== 护理记录 =====================

    @GetMapping("/nurse-records")
    public Result<List<NurseRecord>> listNurseRecords(@RequestParam(required = false) String customerName,
                                                      @RequestParam(required = false) Integer customerId) {
        return Result.ok(nurseService.listNurseRecords(customerName, customerId));
    }

    @DeleteMapping("/nurse-records/{id}")
    public Result<Void> deleteNurseRecord(@PathVariable Integer id, @RequestParam(required = false) String reason) {
        nurseService.deleteNurseRecord(id, reason);
        return Result.ok("护理记录已作废并返还次数", null);
    }
}
