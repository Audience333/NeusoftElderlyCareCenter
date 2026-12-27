package com.neusoft.elderlycare.controller;

import com.neusoft.elderlycare.common.Result;
import com.neusoft.elderlycare.dto.CustomerSaveRequest;
import com.neusoft.elderlycare.dto.IdListRequest;
import com.neusoft.elderlycare.dto.StatusRequest;
import com.neusoft.elderlycare.entity.Backdown;
import com.neusoft.elderlycare.entity.Customer;
import com.neusoft.elderlycare.entity.Outward;
import com.neusoft.elderlycare.entity.User;
import com.neusoft.elderlycare.service.CustomerService;
import com.neusoft.elderlycare.service.HealthService;
import jakarta.validation.Valid;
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
 * 系统管理员：客户管理、退住/外出登记审批
 */
@RestController
@RequestMapping("/api/admin")
public class CustomerController {

    private final CustomerService customerService;
    private final HealthService healthService;
    private final com.neusoft.elderlycare.service.CheckoutService checkoutService;

    public CustomerController(CustomerService customerService, HealthService healthService,
                              com.neusoft.elderlycare.service.CheckoutService checkoutService) {
        this.customerService = customerService;
        this.healthService = healthService;
        this.checkoutService = checkoutService;
    }

    // ===================== 入住登记 / 客户信息 =====================

    @GetMapping("/customers")
    public Result<List<Customer>> listCustomers(@RequestParam(required = false) String name,
                                                @RequestParam(required = false) Integer type,
                                                @RequestParam(required = false) String scope) {
        return Result.ok(customerService.listCustomers(name, type, scope));
    }

    @GetMapping("/settlements")
    public Result<List<java.util.Map<String, Object>>> settlements(@RequestParam(required = false) String status) {
        return Result.ok(checkoutService.listSettlements(status));
    }

    @GetMapping("/customers/{id}")
    public Result<Customer> getCustomer(@PathVariable Integer id) {
        return Result.ok(customerService.getCustomerDetail(id));
    }

    @PostMapping("/customers")
    public Result<Customer> createCustomer(@Valid @RequestBody CustomerSaveRequest request) {
        return Result.ok("客户入住登记成功", customerService.createCustomer(request));
    }

    @PutMapping("/customers/{id}")
    public Result<Customer> updateCustomer(@PathVariable Integer id, @Valid @RequestBody CustomerSaveRequest request) {
        return Result.ok("客户信息修改成功", customerService.updateCustomer(id, request));
    }

    @DeleteMapping("/customers/{id}")
    public Result<Void> deleteCustomer(@PathVariable Integer id) {
        customerService.deleteCustomer(id);
        return Result.ok("客户信息删除成功", null);
    }

    // ===================== 退住登记审批 =====================

    @GetMapping("/backdowns")
    public Result<List<Backdown>> listBackdowns(@RequestParam(required = false) String customerName) {
        return Result.ok(healthService.listAllBackdowns(customerName));
    }

    @PutMapping("/backdowns/{id}/audit")
    public Result<Backdown> auditBackdown(@PathVariable Integer id, @RequestBody StatusRequest request) {
        return Result.ok("退住申请审批完成", healthService.auditBackdown(id, request.getAuditStatus()));
    }

    // ===================== 外出登记审批 =====================

    @GetMapping("/outwards")
    public Result<List<Outward>> listOutwards(@RequestParam(required = false) String customerName) {
        return Result.ok(healthService.listAllOutwards(customerName));
    }

    @PutMapping("/outwards/{id}/audit")
    public Result<Outward> auditOutward(@PathVariable Integer id, @RequestBody StatusRequest request) {
        return Result.ok("外出申请审批完成", healthService.auditOutward(id, request.getAuditStatus()));
    }

    // ===================== 健康管家：设置服务对象 =====================

    @GetMapping("/health-workers")
    public Result<List<User>> listHealthWorkers(@RequestParam(required = false) String name) {
        return Result.ok(healthService.listHealthWorkers(name));
    }

    @GetMapping("/health-workers/{id}/customers")
    public Result<List<Customer>> listWorkerCustomers(@PathVariable Integer id,
                                                      @RequestParam(required = false) String name) {
        return Result.ok(healthService.listWorkerCustomers(id, name));
    }

    @GetMapping("/unassigned-customers")
    public Result<List<Customer>> listUnassignedCustomers(@RequestParam(required = false) String name) {
        return Result.ok(healthService.listUnassignedCustomers(name));
    }

    @PostMapping("/health-workers/{id}/customers")
    public Result<List<Customer>> assignCustomers(@PathVariable Integer id, @RequestBody IdListRequest request) {
        return Result.ok("服务对象设置成功", healthService.assignCustomers(id, request.getCustomerIds()));
    }

    @DeleteMapping("/health-workers/{id}/customers/{customerId}")
    public Result<List<Customer>> removeWorkerCustomer(@PathVariable Integer id, @PathVariable Integer customerId) {
        return Result.ok("已移除服务对象", healthService.removeWorkerCustomer(id, customerId));
    }
}
