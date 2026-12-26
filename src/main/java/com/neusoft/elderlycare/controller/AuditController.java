package com.neusoft.elderlycare.controller;

import com.neusoft.elderlycare.common.Result;
import com.neusoft.elderlycare.service.AuditService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;
import java.util.Map;

/**
 * 质量/审计/感控员接口（角色 11，只读 + 导出）
 */
@RestController
@RequestMapping("/api/audit")
public class AuditController {

    private final AuditService auditService;

    public AuditController(AuditService auditService) {
        this.auditService = auditService;
    }

    @GetMapping("/logs")
    public Result<List<Map<String, Object>>> logs(@RequestParam(required = false) String keyword,
                                                  @RequestParam(required = false) String module,
                                                  @RequestParam(required = false) String method,
                                                  @RequestParam(required = false) String startDate,
                                                  @RequestParam(required = false) String endDate) {
        return Result.ok(auditService.logs(keyword, module, method, startDate, endDate));
    }

    @GetMapping("/nurse-records")
    public Result<List<Map<String, Object>>> nurseRecords(@RequestParam(required = false) String customerName,
                                                          @RequestParam(required = false) Integer auditStatus) {
        return Result.ok(auditService.nurseRecords(customerName, auditStatus));
    }

    @GetMapping("/events")
    public Result<List<Map<String, Object>>> events(@RequestParam(required = false) String status) {
        return Result.ok(auditService.events(status));
    }

    @GetMapping("/approvals")
    public Result<List<Map<String, Object>>> approvals() {
        return Result.ok(auditService.approvals());
    }

    @GetMapping("/export/logs")
    public ResponseEntity<byte[]> exportLogs(@RequestParam(required = false) String keyword,
                                             @RequestParam(required = false) String module,
                                             @RequestParam(required = false) String method,
                                             @RequestParam(required = false) String startDate,
                                             @RequestParam(required = false) String endDate) {
        byte[] data = auditService.exportLogsCsv(keyword, module, method, startDate, endDate);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=operation-logs.csv")
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .body(data);
    }

    @GetMapping("/export/nurse-records")
    public ResponseEntity<byte[]> exportNurseRecords(@RequestParam(required = false) String customerName,
                                                     @RequestParam(required = false) Integer auditStatus) {
        byte[] data = auditService.exportNurseRecordsCsv(customerName, auditStatus);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=nurse-records-audit.csv")
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .body(data);
    }
}
