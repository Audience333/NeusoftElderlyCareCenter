package com.neusoft.elderlycare.controller;

import com.neusoft.elderlycare.common.Result;
import com.neusoft.elderlycare.service.AssessorService;
import com.neusoft.elderlycare.util.UserContext;
import org.springframework.web.bind.annotation.DeleteMapping;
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
 * 入住评估师/销售顾问接口（角色 9）
 */
@RestController
@RequestMapping("/api/assessor")
public class AssessorController {

    private final AssessorService assessorService;

    public AssessorController(AssessorService assessorService) {
        this.assessorService = assessorService;
    }

    @GetMapping("/leads")
    public Result<List<Map<String, Object>>> leads(@RequestParam(required = false) String name,
                                                   @RequestParam(required = false) String status) {
        return Result.ok(assessorService.listLeads(name, status));
    }

    @PostMapping("/leads")
    public Result<Map<String, Object>> saveLead(@RequestBody Map<String, Object> body) {
        return Result.ok("意向客户保存成功", assessorService.saveLead(UserContext.require().getId(), body));
    }

    @DeleteMapping("/leads/{id}")
    public Result<Void> deleteLead(@PathVariable Integer id) {
        assessorService.deleteLead(id);
        return Result.ok("意向客户已删除", null);
    }

    @GetMapping("/assessments")
    public Result<List<Map<String, Object>>> assessments(@RequestParam(required = false) String elderName) {
        return Result.ok(assessorService.listAssessments(elderName));
    }

    @PostMapping("/assessments")
    public Result<Map<String, Object>> saveAssessment(@RequestBody Map<String, Object> body) {
        return Result.ok("入住评估保存成功", assessorService.saveAssessment(body));
    }

    @DeleteMapping("/assessments/{id}")
    public Result<Void> deleteAssessment(@PathVariable Integer id) {
        assessorService.deleteAssessment(id);
        return Result.ok("评估记录已删除", null);
    }

    @GetMapping("/reminders")
    public Result<Map<String, Object>> reminders() {
        return Result.ok(assessorService.reminders());
    }

    @GetMapping("/levels")
    public Result<List<Map<String, Object>>> levels() {
        return Result.ok(assessorService.levelOptions());
    }
}
