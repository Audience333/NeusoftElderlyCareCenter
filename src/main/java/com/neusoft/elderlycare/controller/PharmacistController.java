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
    private final com.neusoft.elderlycare.service.MedicalOrderService medicalOrderService;

    public PharmacistController(PharmacistService pharmacistService,
                                com.neusoft.elderlycare.service.MedicalOrderService medicalOrderService) {
        this.pharmacistService = pharmacistService;
        this.medicalOrderService = medicalOrderService;
    }

    // ===================== 医嘱 / 审核 / 给药单 / 批次库存 =====================
    @GetMapping("/orders")
    public Result<List<Map<String, Object>>> orders(@RequestParam(required = false) String customerName,
                                                    @RequestParam(required = false) String status,
                                                    @RequestParam(required = false) String reviewStatus) {
        return Result.ok(medicalOrderService.orders(customerName, status, reviewStatus));
    }

    @PostMapping("/orders")
    public Result<Map<String, Object>> createOrder(@RequestBody Map<String, Object> body) {
        return Result.ok("医嘱已开具，等待药师审核", medicalOrderService.createOrder(body));
    }

    @PutMapping("/orders/{id}/review")
    public Result<Map<String, Object>> reviewOrder(@PathVariable Integer id, @RequestBody Map<String, Object> body) {
        return Result.ok("医嘱审核完成", medicalOrderService.reviewOrder(id, body));
    }

    @PutMapping("/orders/{id}/stop")
    public Result<Map<String, Object>> stopOrder(@PathVariable Integer id, @RequestBody(required = false) Map<String, Object> body) {
        return Result.ok("医嘱已停用", medicalOrderService.stopOrder(id, body == null ? null : (body.get("reason") == null ? null : String.valueOf(body.get("reason")))));
    }

    @GetMapping("/schedules")
    public Result<List<Map<String, Object>>> schedules(@RequestParam(required = false) String date,
                                                       @RequestParam(required = false) String status,
                                                       @RequestParam(required = false) String customerName) {
        return Result.ok(medicalOrderService.schedules(date, status, customerName));
    }

    @GetMapping("/batches")
    public Result<List<Map<String, Object>>> batches(@RequestParam(required = false) Integer medicineId) {
        return Result.ok(medicalOrderService.batches(medicineId));
    }

    @PostMapping("/batches/stock-in")
    public Result<Map<String, Object>> stockIn(@RequestBody Map<String, Object> body) {
        return Result.ok("批次入库成功", medicalOrderService.stockIn(body));
    }

    @GetMapping("/stock-txns")
    public Result<List<Map<String, Object>>> stockTxns(@RequestParam(required = false) Integer medicineId) {
        return Result.ok(medicalOrderService.stockTxns(medicineId));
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
