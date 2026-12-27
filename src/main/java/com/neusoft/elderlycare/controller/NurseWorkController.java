package com.neusoft.elderlycare.controller;

import com.neusoft.elderlycare.common.Result;
import com.neusoft.elderlycare.entity.Customer;
import com.neusoft.elderlycare.entity.CustomerNurseItem;
import com.neusoft.elderlycare.entity.NurseContent;
import com.neusoft.elderlycare.service.NurseWorkService;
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
 * 护士/护士长工作台接口（角色 4，按楼层数据范围控制）
 */
@RestController
@RequestMapping("/api/nurse")
public class NurseWorkController {

    private final NurseWorkService nurseWorkService;
    private final com.neusoft.elderlycare.service.MedicalOrderService medicalOrderService;

    public NurseWorkController(NurseWorkService nurseWorkService,
                               com.neusoft.elderlycare.service.MedicalOrderService medicalOrderService) {
        this.nurseWorkService = nurseWorkService;
        this.medicalOrderService = medicalOrderService;
    }

    // ===================== 护士给药执行（按给药单，角色 4） =====================
    @GetMapping("/medication-schedules")
    public Result<List<Map<String, Object>>> medicationSchedules(@RequestParam(required = false) String date,
                                                                 @RequestParam(required = false) String status,
                                                                 @RequestParam(required = false) String customerName) {
        return Result.ok(medicalOrderService.schedules(date, status, customerName));
    }

    @PutMapping("/medication-schedules/{id}/administer")
    public Result<Map<String, Object>> administer(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        return Result.ok("给药已执行", medicalOrderService.administer(id, body == null ? Map.of() : body, UserContext.require()));
    }

    @PutMapping("/medication-schedules/{id}/refuse")
    public Result<Map<String, Object>> refuse(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        return Result.ok("已登记拒服", medicalOrderService.refuse(id, body == null ? Map.of() : body, UserContext.require()));
    }

    @GetMapping("/medication-checkers")
    public Result<List<Map<String, Object>>> medicationCheckers() {
        return Result.ok(medicalOrderService.checkerOptions());
    }

    @GetMapping("/customers")
    public Result<List<Customer>> customers(@RequestParam(required = false) String name) {
        return Result.ok(nurseWorkService.listCustomers(UserContext.require().getId(), name));
    }

    @GetMapping("/customers/{id}/care")
    public Result<Map<String, Object>> care(@PathVariable Integer id) {
        return Result.ok(nurseWorkService.getCare(UserContext.require().getId(), id));
    }

    @GetMapping("/customers/{id}/available-items")
    public Result<List<NurseContent>> availableItems(@PathVariable Integer id, @RequestParam(required = false) String name) {
        return Result.ok(nurseWorkService.availableItems(UserContext.require().getId(), id, name));
    }

    @PostMapping("/customers/{id}/items")
    public Result<List<CustomerNurseItem>> addItem(@PathVariable Integer id, @RequestBody Map<String, Object> body) {
        return Result.ok("护理项目已添加到护理计划", nurseWorkService.addCareItem(UserContext.require().getId(), id, body));
    }

    @DeleteMapping("/customers/{id}/items/{itemId}")
    public Result<Void> removeItem(@PathVariable Integer id, @PathVariable Integer itemId) {
        nurseWorkService.removeCareItem(UserContext.require().getId(), id, itemId);
        return Result.ok("护理项目已从护理计划移除", null);
    }

    @GetMapping("/records")
    public Result<List<Map<String, Object>>> records(@RequestParam(required = false) String customerName,
                                                     @RequestParam(required = false) Integer auditStatus) {
        return Result.ok(nurseWorkService.listRecords(UserContext.require().getId(), customerName, auditStatus));
    }

    @PutMapping("/records/{id}/audit")
    public Result<Map<String, Object>> audit(@PathVariable Integer id, @RequestBody Map<String, Object> body) {
        return Result.ok("护理记录审核完成", nurseWorkService.auditRecord(UserContext.require().getId(), id, body));
    }

    @GetMapping("/events")
    public Result<List<Map<String, Object>>> events(@RequestParam(required = false) String status) {
        return Result.ok(nurseWorkService.listEvents(UserContext.require().getId(), status));
    }

    @PostMapping("/events")
    public Result<Map<String, Object>> createEvent(@RequestBody Map<String, Object> body) {
        return Result.ok("异常事件已上报", nurseWorkService.createEvent(UserContext.require().getId(), body));
    }

    @PutMapping("/events/{id}")
    public Result<Map<String, Object>> handleEvent(@PathVariable Integer id, @RequestBody Map<String, Object> body) {
        return Result.ok("异常事件处置已更新", nurseWorkService.handleEvent(UserContext.require().getId(), id, body));
    }

    @GetMapping("/reminders")
    public Result<Map<String, Object>> reminders() {
        return Result.ok(nurseWorkService.reminders(UserContext.require().getId()));
    }
}
