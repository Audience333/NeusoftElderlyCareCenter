package com.neusoft.elderlycare.controller;

import com.neusoft.elderlycare.common.Result;
import com.neusoft.elderlycare.service.ActivityService;
import com.neusoft.elderlycare.service.ReceptionService;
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
 * 前台/客服工作台接口（角色 6）
 */
@RestController
@RequestMapping("/api/reception")
public class ReceptionController {

    private final ReceptionService receptionService;
    private final ActivityService activityService;

    public ReceptionController(ReceptionService receptionService, ActivityService activityService) {
        this.receptionService = receptionService;
        this.activityService = activityService;
    }

    @GetMapping("/customers")
    public Result<List<Map<String, Object>>> customers(@RequestParam(required = false) String name) {
        return Result.ok(receptionService.customers(name));
    }

    @GetMapping("/visits")
    public Result<List<Map<String, Object>>> visits(@RequestParam(required = false) String customerName,
                                                    @RequestParam(required = false) String status) {
        return Result.ok(receptionService.listVisits(customerName, status));
    }

    @PostMapping("/visits")
    public Result<Map<String, Object>> createVisit(@RequestBody Map<String, Object> body) {
        return Result.ok("探视登记成功", receptionService.createVisit(UserContext.require().getId(), body));
    }

    @PutMapping("/visits/{id}")
    public Result<Map<String, Object>> updateVisit(@PathVariable Integer id, @RequestBody Map<String, Object> body) {
        return Result.ok("探视状态已更新", receptionService.updateVisit(id, body));
    }

    @GetMapping("/tickets")
    public Result<List<Map<String, Object>>> tickets(@RequestParam(required = false) String status,
                                                     @RequestParam(required = false) String type,
                                                     @RequestParam(required = false) String customerName) {
        return Result.ok(receptionService.listTickets(status, type, customerName));
    }

    @PostMapping("/tickets")
    public Result<Map<String, Object>> createTicket(@RequestBody Map<String, Object> body) {
        return Result.ok("服务工单已创建", receptionService.createTicket(UserContext.require().getId(), body));
    }

    @PutMapping("/tickets/{id}")
    public Result<Map<String, Object>> updateTicket(@PathVariable Integer id, @RequestBody Map<String, Object> body) {
        return Result.ok("服务工单已更新", receptionService.updateTicket(UserContext.require().getId(), id, body));
    }

    @GetMapping("/family-requests")
    public Result<List<Map<String, Object>>> familyRequests(@RequestParam(required = false) String status) {
        return Result.ok(receptionService.listFamilyRequests(status));
    }

    @PutMapping("/family-requests/{id}")
    public Result<Map<String, Object>> handleFamilyRequest(@PathVariable Integer id, @RequestBody Map<String, Object> body) {
        return Result.ok("家属申请处理已更新", receptionService.handleFamilyRequest(id, body));
    }

    @GetMapping("/activities")
    public Result<List<Map<String, Object>>> activities() {
        return Result.ok(activityService.listActivities());
    }

    @PostMapping("/activities")
    public Result<Map<String, Object>> createActivity(@RequestBody Map<String, Object> body) {
        return Result.ok("活动创建成功", activityService.createActivity(UserContext.require().getId(), body));
    }

    @PutMapping("/activities/{id}")
    public Result<Map<String, Object>> updateActivity(@PathVariable Integer id, @RequestBody Map<String, Object> body) {
        return Result.ok("活动更新成功", activityService.updateActivity(id, body));
    }

    @DeleteMapping("/activities/{id}")
    public Result<Void> deleteActivity(@PathVariable Integer id) {
        activityService.deleteActivity(id);
        return Result.ok("活动已删除", null);
    }

    @GetMapping("/activities/{id}/signups")
    public Result<List<Map<String, Object>>> signups(@PathVariable Integer id) {
        return Result.ok(activityService.listSignups(id));
    }

    @PostMapping("/activities/{id}/signups")
    public Result<Map<String, Object>> signup(@PathVariable Integer id, @RequestBody Map<String, Object> body) {
        Integer customerId = body.get("customerId") == null ? null : Integer.valueOf(String.valueOf(body.get("customerId")));
        return Result.ok("报名成功", activityService.signup(id, customerId, UserContext.require().getId()));
    }

    @PutMapping("/signups/{id}/checkin")
    public Result<Map<String, Object>> checkin(@PathVariable Integer id, @RequestBody(required = false) Map<String, Object> body) {
        return Result.ok("签到状态已更新", activityService.checkin(id, UserContext.require().getId(), body));
    }

    @DeleteMapping("/signups/{id}")
    public Result<Void> removeSignup(@PathVariable Integer id) {
        activityService.removeSignup(id);
        return Result.ok("报名记录已移除", null);
    }
}
