package com.neusoft.elderlycare.controller;

import com.neusoft.elderlycare.common.Result;
import com.neusoft.elderlycare.dto.BackdownApplyRequest;
import com.neusoft.elderlycare.dto.NurseRecordRequest;
import com.neusoft.elderlycare.dto.OutwardApplyRequest;
import com.neusoft.elderlycare.dto.ReturnRequest;
import com.neusoft.elderlycare.entity.Backdown;
import com.neusoft.elderlycare.entity.Customer;
import com.neusoft.elderlycare.entity.CustomerNurseItem;
import com.neusoft.elderlycare.entity.NurseRecord;
import com.neusoft.elderlycare.entity.Outward;
import com.neusoft.elderlycare.service.HealthService;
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

/**
 * 健康管家（护工）：日常护理、服务对象护理记录、外出申请、退住申请
 */
@RestController
@RequestMapping("/api/health")
public class HealthWorkerController {

    private final HealthService healthService;

    public HealthWorkerController(HealthService healthService) {
        this.healthService = healthService;
    }

    @GetMapping("/customers")
    public Result<List<Customer>> ownCustomers(@RequestParam(required = false) String name) {
        return Result.ok(healthService.listOwnCustomers(UserContext.require().getId(), name));
    }

    @GetMapping("/customers/{id}/nurse-items")
    public Result<List<CustomerNurseItem>> customerNurseItems(@PathVariable Integer id) {
        return Result.ok(healthService.getDailyCareItems(UserContext.require().getId(), id));
    }

    @PostMapping("/nurse-records")
    public Result<NurseRecord> addNurseRecord(@RequestBody NurseRecordRequest request) {
        return Result.ok("护理记录添加成功", healthService.addNurseRecord(UserContext.require().getId(), request));
    }

    @GetMapping("/nurse-records")
    public Result<List<NurseRecord>> ownNurseRecords(@RequestParam(required = false) Integer customerId,
                                                     @RequestParam(required = false) String customerName) {
        return Result.ok(healthService.listOwnNurseRecords(UserContext.require().getId(), customerId, customerName));
    }

    @DeleteMapping("/nurse-records/{id}")
    public Result<Void> deleteOwnNurseRecord(@PathVariable Integer id) {
        healthService.deleteOwnNurseRecord(UserContext.require().getId(), id);
        return Result.ok("护理记录已移除", null);
    }

    @GetMapping("/outwards")
    public Result<List<Outward>> ownOutwards(@RequestParam(required = false) String customerName) {
        return Result.ok(healthService.listOwnOutwards(UserContext.require().getId(), customerName));
    }

    @PostMapping("/outwards")
    public Result<Outward> applyOutward(@RequestBody OutwardApplyRequest request) {
        return Result.ok("外出申请提交成功", healthService.applyOutward(UserContext.require().getId(), request));
    }

    @PutMapping("/outwards/{id}/return")
    public Result<Outward> registerReturn(@PathVariable Integer id, @RequestBody(required = false) ReturnRequest request) {
        return Result.ok("回院登记成功", healthService.registerReturn(UserContext.require().getId(), id,
                request == null ? null : request.getActualReturnTime()));
    }

    @GetMapping("/backdowns")
    public Result<List<Backdown>> ownBackdowns(@RequestParam(required = false) String customerName) {
        return Result.ok(healthService.listOwnBackdowns(UserContext.require().getId(), customerName));
    }

    @PostMapping("/backdowns")
    public Result<Backdown> applyBackdown(@RequestBody BackdownApplyRequest request) {
        return Result.ok("退住申请提交成功", healthService.applyBackdown(UserContext.require().getId(), request));
    }
}
