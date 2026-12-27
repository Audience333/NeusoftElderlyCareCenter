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

    /** 执行已批准的退款：生成 BILL_REFUND 流水（退款不重新产生应收） */
    @PostMapping("/refunds/{id}/execute")
    public Result<Map<String, Object>> executeRefund(@PathVariable Integer id) {
        return Result.ok("退款已执行并生成退款流水", financeService.executeRefund(id));
    }

    /** 作废收款：插入反向调整流水 */
    @PostMapping("/payments/{txnId}/void")
    public Result<Map<String, Object>> voidPayment(@PathVariable Long txnId, @RequestBody Map<String, Object> body) {
        return Result.ok("收款已作废", financeService.voidPayment(txnId, body.get("reason") == null ? null : String.valueOf(body.get("reason"))));
    }

    /** 押金收取 */
    @PostMapping("/deposits")
    public Result<Map<String, Object>> collectDeposit(@RequestBody Map<String, Object> body) {
        return Result.ok("押金收取成功", financeService.collectDeposit(body));
    }

    /** 押金退还 */
    @PostMapping("/deposits/refund")
    public Result<Map<String, Object>> refundDeposit(@RequestBody Map<String, Object> body) {
        return Result.ok("押金退还成功", financeService.refundDeposit(body));
    }

    @GetMapping("/deposits/{stayId}")
    public Result<Map<String, Object>> depositSummary(@PathVariable Long stayId) {
        return Result.ok(financeService.depositSummary(stayId));
    }

    @GetMapping("/transactions")
    public Result<List<Map<String, Object>>> transactions(@RequestParam(required = false) Long stayId,
                                                          @RequestParam(required = false) Long billId) {
        return Result.ok(financeService.transactions(stayId, billId));
    }

    @GetMapping("/bills/{id}/items")
    public Result<List<Map<String, Object>>> billItems(@PathVariable Integer id) {
        return Result.ok(financeService.billItems(id));
    }

    /** 月度自动出账（可按账期重跑，幂等） */
    @PostMapping("/billing/run")
    public Result<Map<String, Object>> runBilling(@RequestBody(required = false) Map<String, Object> body) {
        String period = body == null || body.get("period") == null ? null : String.valueOf(body.get("period"));
        return Result.ok("出账完成", financeService.runBilling(period));
    }

    @GetMapping("/billing/runs")
    public Result<List<Map<String, Object>>> billingRuns() {
        return Result.ok(financeService.billingRuns());
    }

    /** 退住结算单列表 */
    @GetMapping("/settlements")
    public Result<List<Map<String, Object>>> settlements(@RequestParam(required = false) String status) {
        return Result.ok(financeService.settlements(status));
    }
}
