package com.neusoft.elderlycare.controller;

import com.neusoft.elderlycare.common.Result;
import com.neusoft.elderlycare.service.ActivityService;
import com.neusoft.elderlycare.util.UserContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 志愿者/活动人员接口（角色 12）：查看活动排期、为老人报名/签到、记录服务时长
 */
@RestController
@RequestMapping("/api/volunteer")
public class VolunteerController {

    private final ActivityService activityService;

    public VolunteerController(ActivityService activityService) {
        this.activityService = activityService;
    }

    @GetMapping("/customers")
    public Result<List<Map<String, Object>>> customers() {
        return Result.ok(activityService.customerOptions());
    }

    @GetMapping("/activities")
    public Result<List<Map<String, Object>>> activities() {
        return Result.ok(activityService.listActivities());
    }

    @GetMapping("/activities/{id}/participants")
    public Result<List<Map<String, Object>>> participants(@PathVariable Integer id) {
        return Result.ok(activityService.listSignups(id));
    }

    @PostMapping("/activities/{id}/signups")
    public Result<Map<String, Object>> signup(@PathVariable Integer id, @RequestBody Map<String, Object> body) {
        Integer customerId = body.get("customerId") == null ? null : Integer.valueOf(String.valueOf(body.get("customerId")));
        return Result.ok("报名成功", activityService.signup(id, customerId, UserContext.require().getId()));
    }

    @PutMapping("/signups/{id}/checkin")
    public Result<Map<String, Object>> checkin(@PathVariable Integer id, @RequestBody(required = false) Map<String, Object> body) {
        return Result.ok("签到成功，服务时长已记录", activityService.checkin(id, UserContext.require().getId(), body));
    }

    @GetMapping("/service-hours")
    public Result<Map<String, Object>> serviceHours() {
        return Result.ok(activityService.volunteerServiceHours(UserContext.require().getId()));
    }
}
