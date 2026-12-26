package com.neusoft.elderlycare.controller;

import com.neusoft.elderlycare.common.Result;
import com.neusoft.elderlycare.service.PharmacistService;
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
 * 药房/用药管理员接口（角色 10）
 */
@RestController
@RequestMapping("/api/pharmacist")
public class PharmacistController {

    private final PharmacistService pharmacistService;

    public PharmacistController(PharmacistService pharmacistService) {
        this.pharmacistService = pharmacistService;
    }

    @GetMapping("/medicines")
    public Result<List<Map<String, Object>>> medicines(@RequestParam(required = false) String name) {
        return Result.ok(pharmacistService.medicines(name));
    }

    @PostMapping("/medicines")
    public Result<Map<String, Object>> saveMedicine(@RequestBody Map<String, Object> body) {
        return Result.ok("药品保存成功", pharmacistService.saveMedicine(body));
    }

    @DeleteMapping("/medicines/{id}")
    public Result<Void> deleteMedicine(@PathVariable Integer id) {
        pharmacistService.deleteMedicine(id);
        return Result.ok("药品已删除", null);
    }

    @GetMapping("/alerts")
    public Result<Map<String, Object>> alerts() {
        return Result.ok(pharmacistService.alerts());
    }

    @GetMapping("/customers")
    public Result<List<Map<String, Object>>> customers() {
        return Result.ok(pharmacistService.customers());
    }

    @GetMapping("/plans")
    public Result<List<Map<String, Object>>> plans(@RequestParam(required = false) String customerName,
                                                   @RequestParam(required = false) String status) {
        return Result.ok(pharmacistService.plans(customerName, status));
    }

    @PostMapping("/plans")
    public Result<Map<String, Object>> savePlan(@RequestBody Map<String, Object> body) {
        return Result.ok("用药计划保存成功", pharmacistService.savePlan(UserContext.require().getId(), body));
    }

    @PutMapping("/plans/{id}/stop")
    public Result<Map<String, Object>> stopPlan(@PathVariable Integer id) {
        return Result.ok("用药计划已停用", pharmacistService.stopPlan(id));
    }

    @GetMapping("/records")
    public Result<List<Map<String, Object>>> records(@RequestParam(required = false) String customerName) {
        return Result.ok(pharmacistService.records(customerName));
    }

    @PostMapping("/records")
    public Result<Map<String, Object>> dispense(@RequestBody Map<String, Object> body) {
        return Result.ok("发药执行成功", pharmacistService.dispense(UserContext.require().getId(), body));
    }
}
