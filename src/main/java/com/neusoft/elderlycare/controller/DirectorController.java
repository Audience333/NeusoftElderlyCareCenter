package com.neusoft.elderlycare.controller;

import com.neusoft.elderlycare.common.Result;
import com.neusoft.elderlycare.service.DirectorService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 院长/运营主管接口（角色 5）：经营看板 + 异常事件/退费审批
 */
@RestController
@RequestMapping("/api/director")
public class DirectorController {

    private final DirectorService directorService;

    public DirectorController(DirectorService directorService) {
        this.directorService = directorService;
    }

    @GetMapping("/dashboard")
    public Result<Map<String, Object>> dashboard() {
        return Result.ok(directorService.dashboard());
    }

    @GetMapping("/events")
    public Result<List<Map<String, Object>>> events(@RequestParam(required = false) String status) {
        return Result.ok(directorService.listEvents(status));
    }

    @PutMapping("/events/{id}/audit")
    public Result<Map<String, Object>> auditEvent(@PathVariable Integer id, @RequestBody Map<String, Object> body) {
        return Result.ok("异常事件审核完成", directorService.auditEvent(id, body));
    }

    @GetMapping("/refunds")
    public Result<List<Map<String, Object>>> refunds(@RequestParam(required = false) String status) {
        return Result.ok(directorService.listRefunds(status));
    }

    @PutMapping("/refunds/{id}/audit")
    public Result<Map<String, Object>> auditRefund(@PathVariable Integer id, @RequestBody Map<String, Object> body) {
        return Result.ok("退款申请审批完成", directorService.auditRefund(id, body));
    }
}
