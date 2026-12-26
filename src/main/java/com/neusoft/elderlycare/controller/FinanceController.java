package com.neusoft.elderlycare.controller;

import com.neusoft.elderlycare.common.Result;
import com.neusoft.elderlycare.service.FinanceService;
import com.neusoft.elderlycare.util.UserContext;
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
 * 财务/收费员接口（角色 8）
 */
@RestController
@RequestMapping("/api/finance")
public class FinanceController {

    private final FinanceService financeService;

    public FinanceController(FinanceService financeService) {
        this.financeService = financeService;
    }

    @GetMapping("/customers")
    public Result<List<Map<String, Object>>> customers() {
        return Result.ok(financeService.customers());
    }

    @GetMapping("/summary")
    public Result<Map<String, Object>> summary() {
        return Result.ok(financeService.summary());
    }

    @GetMapping("/bills")
    public Result<List<Map<String, Object>>> bills(@RequestParam(required = false) String customerName,
                                                   @RequestParam(required = false) String status,
                                                   @RequestParam(required = false) String billType) {
        return Result.ok(financeService.bills(customerName, status, billType));
    }

    @PostMapping("/bills")
    public Result<Map<String, Object>> createBill(@RequestBody Map<String, Object> body) {
        return Result.ok("账单创建成功", financeService.createBill(UserContext.require().getId(), body));
    }

    @PostMapping("/bills/batch")
    public Result<Map<String, Object>> batchGenerate(@RequestBody Map<String, Object> body) {
        return Result.ok("批量生成账单完成", financeService.batchGenerate(body));
    }

    @PutMapping("/bills/{id}/cancel")
    public Result<Map<String, Object>> cancelBill(@PathVariable Integer id) {
        return Result.ok("账单已取消", financeService.cancelBill(id));
    }

    @GetMapping("/bills/{id}/payments")
    public Result<List<Map<String, Object>>> payments(@PathVariable Integer id) {
        return Result.ok(financeService.payments(id));
    }

    @PostMapping("/bills/{id}/payments")
    public Result<Map<String, Object>> payBill(@PathVariable Integer id, @RequestBody Map<String, Object> body) {
        return Result.ok("收款成功", financeService.payBill(id, body));
    }

    @PostMapping("/bills/{id}/refund")
    public Result<Map<String, Object>> requestRefund(@PathVariable Integer id, @RequestBody Map<String, Object> body) {
        return Result.ok("退款申请已提交，等待院长/运营主管审批", financeService.requestRefund(UserContext.require().getId(), id, body));
    }

    @GetMapping("/refunds")
    public Result<List<Map<String, Object>>> refunds(@RequestParam(required = false) String status) {
        return Result.ok(financeService.refunds(status));
    }
}
