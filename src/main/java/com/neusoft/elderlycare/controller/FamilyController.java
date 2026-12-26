package com.neusoft.elderlycare.controller;

import com.neusoft.elderlycare.common.Result;
import com.neusoft.elderlycare.dto.RenewRequest;
import com.neusoft.elderlycare.service.FamilyService;
import com.neusoft.elderlycare.util.UserContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 家属/老人 H5 端接口（角色 3 家属/监护人，角色 13 老人本人）
 */
@RestController
@RequestMapping("/api/family")
public class FamilyController {

    private final FamilyService familyService;

    public FamilyController(FamilyService familyService) {
        this.familyService = familyService;
    }

    @GetMapping("/customers")
    public Result<List<Map<String, Object>>> boundCustomers() {
        return Result.ok(familyService.boundCustomers(UserContext.require().getId()));
    }

    @GetMapping("/overview")
    public Result<Map<String, Object>> overview(@RequestParam(required = false) Integer customerId) {
        return Result.ok(familyService.overview(UserContext.require().getId(), customerId));
    }

    @GetMapping("/bills")
    public Result<List<Map<String, Object>>> bills(@RequestParam(required = false) Integer customerId) {
        return Result.ok(familyService.bills(UserContext.require().getId(), customerId));
    }

    @PostMapping("/bills/{billId}/pay")
    public Result<Map<String, Object>> payBill(@PathVariable Integer billId) {
        return Result.ok("账单支付成功", familyService.payBill(UserContext.require().getId(), billId));
    }

    @PostMapping("/customer-nurse-items/{id}/renew")
    public Result<Map<String, Object>> renewItem(@PathVariable Integer id, @RequestBody RenewRequest request) {
        return Result.ok("护理项目续费成功", familyService.renewItem(UserContext.require().getId(), id, request));
    }

    @GetMapping("/requests")
    public Result<List<Map<String, Object>>> listRequests(@RequestParam(required = false) Integer customerId) {
        return Result.ok(familyService.listRequests(UserContext.require().getId(), customerId));
    }

    @PostMapping("/requests")
    public Result<Map<String, Object>> submitRequest(@RequestBody Map<String, Object> body) {
        return Result.ok("申请已提交，工作人员会尽快与您联系", familyService.submitRequest(UserContext.require().getId(), body));
    }

    @GetMapping("/tickets")
    public Result<List<Map<String, Object>>> listTickets() {
        return Result.ok(familyService.listTickets(UserContext.require().getId()));
    }

    @PostMapping("/tickets")
    public Result<Map<String, Object>> submitTicket(@RequestBody Map<String, Object> body) {
        return Result.ok("提交成功", familyService.submitTicket(UserContext.require().getId(), body));
    }
}
