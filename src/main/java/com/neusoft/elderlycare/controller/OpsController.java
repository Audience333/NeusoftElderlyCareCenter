package com.neusoft.elderlycare.controller;

import com.neusoft.elderlycare.common.BusinessException;
import com.neusoft.elderlycare.common.Result;
import com.neusoft.elderlycare.security.RequirePerm;
import com.neusoft.elderlycare.service.OpsBedService;
import com.neusoft.elderlycare.service.OpsCareService;
import com.neusoft.elderlycare.service.OpsInsightService;
import com.neusoft.elderlycare.service.OpsSupportService;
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
 * 运营中心：所有写操作均标注动作级权限码（@RequirePerm），GET 查询对具备运营中心基础访问权的角色开放。
 * 离线补录、备份记录为已冻结的台账型入口，写操作返回 410。
 */
@RestController
@RequestMapping("/api/ops")
public class OpsController {

    private final OpsBedService bedService;
    private final OpsCareService careService;
    private final OpsSupportService supportService;
    private final OpsInsightService insightService;

    public OpsController(OpsBedService bedService, OpsCareService careService,
                         OpsSupportService supportService, OpsInsightService insightService) {
        this.bedService = bedService;
        this.careService = careService;
        this.supportService = supportService;
        this.insightService = insightService;
    }

    // ===================== 床位档案与运维 =====================
    @GetMapping("/bed-types")
    public Result<List<Map<String, Object>>> bedTypes() { return Result.ok(bedService.bedTypes()); }

    @RequirePerm("ops:master:manage")
    @PostMapping("/bed-types")
    public Result<Map<String, Object>> saveBedType(@RequestBody Map<String, Object> body) { return Result.ok("床位类型保存成功", bedService.saveBedType(body)); }

    @GetMapping("/rooms")
    public Result<List<Map<String, Object>>> rooms() { return Result.ok(bedService.rooms()); }

    @RequirePerm("ops:master:manage")
    @PutMapping("/rooms/{id}")
    public Result<Map<String, Object>> saveRoom(@PathVariable Integer id, @RequestBody Map<String, Object> body) { return Result.ok("房间档案保存成功", bedService.saveRoom(id, body)); }

    @GetMapping("/beds")
    public Result<List<Map<String, Object>>> beds() { return Result.ok(bedService.bedsOverview()); }

    @RequirePerm("ops:master:manage")
    @PutMapping("/beds/{id}")
    public Result<Map<String, Object>> saveBed(@PathVariable Integer id, @RequestBody Map<String, Object> body) { return Result.ok("床位档案保存成功", bedService.saveBed(id, body)); }

    @GetMapping("/faults")
    public Result<List<Map<String, Object>>> faults(@RequestParam(required = false) String status) { return Result.ok(bedService.listFaults(status)); }

    @GetMapping("/faults/{id}/logs")
    public Result<List<Map<String, Object>>> faultLogs(@PathVariable Integer id) { return Result.ok(bedService.faultLogs(id)); }

    @RequirePerm("ops:fault:report")
    @PostMapping("/faults")
    public Result<Map<String, Object>> reportFault(@RequestBody Map<String, Object> body) { return Result.ok("故障报修成功，床位已锁定", bedService.reportFault(body)); }

    @RequirePerm("ops:fault:repair")
    @PutMapping("/faults/{id}/accept")
    public Result<Map<String, Object>> acceptFault(@PathVariable Integer id, @RequestBody(required = false) Map<String, Object> body) { return Result.ok("已受理，开始维修", bedService.acceptFault(id, body == null ? Map.of() : body)); }

    @RequirePerm("ops:fault:repair")
    @PutMapping("/faults/{id}/complete")
    public Result<Map<String, Object>> completeRepair(@PathVariable Integer id, @RequestBody Map<String, Object> body) { return Result.ok("维修完成，等待验收", bedService.completeRepair(id, body)); }

    @RequirePerm("ops:fault:accept")
    @PutMapping("/faults/{id}/acceptance")
    public Result<Map<String, Object>> acceptRepair(@PathVariable Integer id, @RequestBody Map<String, Object> body) { return Result.ok("维修验收已处理", bedService.acceptRepair(id, body)); }

    @RequirePerm("ops:fault:accept")
    @PutMapping("/faults/{id}/scrap")
    public Result<Map<String, Object>> scrapFault(@PathVariable Integer id, @RequestBody(required = false) Map<String, Object> body) { return Result.ok("床位已报废停用", bedService.scrapFault(id, body == null ? Map.of() : body)); }

    @RequirePerm("ops:fault:transfer")
    @PostMapping("/faults/{id}/transfer")
    public Result<Map<String, Object>> transferForFault(@PathVariable Integer id, @RequestBody Map<String, Object> body) { return Result.ok("应急调换成功", bedService.transferForFault(id, body)); }

    @GetMapping("/cleanings")
    public Result<List<Map<String, Object>>> cleanings(@RequestParam(required = false) String status) { return Result.ok(bedService.listCleanings(status)); }

    @RequirePerm("ops:cleaning:execute")
    @PostMapping("/cleanings")
    public Result<Map<String, Object>> createCleaning(@RequestBody Map<String, Object> body) { return Result.ok("清洁消毒任务已创建", bedService.createCleaning(body)); }

    @RequirePerm("ops:cleaning:execute")
    @PutMapping("/cleanings/{id}/finish")
    public Result<Map<String, Object>> finishCleaning(@PathVariable Integer id, @RequestBody(required = false) Map<String, Object> body) { return Result.ok("已提交验收", bedService.finishCleaning(id, body == null ? Map.of() : body)); }

    @RequirePerm("ops:cleaning:inspect")
    @PutMapping("/cleanings/{id}/inspect")
    public Result<Map<String, Object>> inspectCleaning(@PathVariable Integer id, @RequestBody Map<String, Object> body) { return Result.ok("清洁消毒验收已处理", bedService.inspectCleaning(id, body)); }

    @GetMapping("/isolations")
    public Result<List<Map<String, Object>>> isolations(@RequestParam(required = false) String status) { return Result.ok(bedService.listIsolations(status)); }

    @RequirePerm("ops:isolation:assess")
    @PostMapping("/isolations")
    public Result<Map<String, Object>> saveIsolation(@RequestBody Map<String, Object> body) { return Result.ok("隔离评估已登记", bedService.saveIsolation(body)); }

    @RequirePerm("ops:isolation:release")
    @PutMapping("/isolations/{id}/release")
    public Result<Map<String, Object>> releaseIsolation(@PathVariable Integer id, @RequestBody(required = false) Map<String, Object> body) { return Result.ok("隔离措施已解除", bedService.releaseIsolation(id, body == null ? Map.of() : body)); }

    @GetMapping("/overrides")
    public Result<List<Map<String, Object>>> overrides(@RequestParam(required = false) String status) { return Result.ok(bedService.listOverrides(status)); }

    @RequirePerm("ops:override:apply")
    @PostMapping("/overrides")
    public Result<Map<String, Object>> saveOverride(@RequestBody Map<String, Object> body) { return Result.ok("特批申请已提交", bedService.saveOverride(body)); }

    @RequirePerm("ops:override:audit")
    @PutMapping("/overrides/{id}/audit")
    public Result<Map<String, Object>> auditOverride(@PathVariable Integer id, @RequestBody Map<String, Object> body) { return Result.ok("特批审批完成", bedService.auditOverride(id, body)); }

    @GetMapping("/stays")
    public Result<List<Map<String, Object>>> stays(@RequestParam(required = false) String customerName, @RequestParam(required = false) String stayStatus) { return Result.ok(bedService.listStays(customerName, stayStatus)); }

    @PutMapping("/stays/{customerId}")
    public Result<Map<String, Object>> updateStay(@PathVariable Integer customerId, @RequestBody Map<String, Object> body) {
        throw new BusinessException(410, "该入口已下线：居住状态只能通过入住登记、外出/回院、退住结算流程变更");
    }

    @GetMapping("/holds")
    public Result<List<Map<String, Object>>> holds(@RequestParam(required = false) String status) { return Result.ok(bedService.listHolds(status)); }

    @RequirePerm("ops:hold:manage")
    @PostMapping("/holds")
    public Result<Map<String, Object>> saveHold(@RequestBody Map<String, Object> body) { return Result.ok("保留/短住登记成功", bedService.saveHold(UserContext.require().getId(), body)); }

    @RequirePerm("ops:hold:manage")
    @PutMapping("/holds/{id}/release")
    public Result<Map<String, Object>> releaseHold(@PathVariable Integer id, @RequestBody(required = false) Map<String, Object> body) { return Result.ok("已释放", bedService.releaseHold(id, body == null ? Map.of() : body)); }

    // ===================== 评估、照护与排班 =====================
    @GetMapping("/levels")
    public Result<List<Map<String, Object>>> levels() { return Result.ok(careService.levels()); }

    @GetMapping("/assessments")
    public Result<List<Map<String, Object>>> assessments(@RequestParam(required = false) String customerName) { return Result.ok(careService.assessments(customerName)); }

    @RequirePerm("ops:care:manage")
    @PostMapping("/assessments")
    public Result<Map<String, Object>> saveAssessment(@RequestBody Map<String, Object> body) { return Result.ok("评估保存成功", careService.saveAssessment(body)); }

    @GetMapping("/care-tags")
    public Result<List<Map<String, Object>>> careTags(@RequestParam(required = false) Integer customerId) { return Result.ok(careService.careTags(customerId)); }

    @RequirePerm("ops:care:manage")
    @PostMapping("/care-tags")
    public Result<Map<String, Object>> saveCareTag(@RequestBody Map<String, Object> body) { return Result.ok("风险标签已添加", careService.saveCareTag(body)); }

    @RequirePerm("ops:care:manage")
    @DeleteMapping("/care-tags/{id}")
    public Result<Void> deleteCareTag(@PathVariable Integer id) { careService.deleteCareTag(id); return Result.ok("风险标签已移除", null); }

    @GetMapping("/care-plans")
    public Result<List<Map<String, Object>>> carePlans(@RequestParam(required = false) Integer customerId) { return Result.ok(careService.carePlans(customerId)); }

    @RequirePerm("ops:care:manage")
    @PostMapping("/care-plans")
    public Result<Map<String, Object>> saveCarePlan(@RequestBody Map<String, Object> body) { return Result.ok("护理计划保存成功", careService.saveCarePlan(body)); }

    @GetMapping("/care-tasks")
    public Result<List<Map<String, Object>>> careTasks(@RequestParam(required = false) String status, @RequestParam(required = false) String customerName) { return Result.ok(careService.careTasks(status, customerName)); }

    @RequirePerm("ops:task:manage")
    @PostMapping("/care-tasks")
    public Result<Map<String, Object>> saveTask(@RequestBody Map<String, Object> body) { return Result.ok("护理任务已创建", careService.saveTask(body)); }

    @RequirePerm("ops:task:manage")
    @PutMapping("/care-tasks/{id}/complete")
    public Result<Map<String, Object>> completeTask(@PathVariable Integer id, @RequestBody(required = false) Map<String, Object> body) { return Result.ok("任务已完成", careService.completeTask(id, body == null ? Map.of() : body)); }

    @RequirePerm("ops:task:manage")
    @PutMapping("/care-tasks/{id}/cancel")
    public Result<Map<String, Object>> cancelTask(@PathVariable Integer id) { return Result.ok("任务已取消", careService.cancelTask(id)); }

    @GetMapping("/handovers")
    public Result<List<Map<String, Object>>> handovers() { return Result.ok(careService.handovers()); }

    @RequirePerm("ops:handover:manage")
    @PostMapping("/handovers")
    public Result<Map<String, Object>> saveHandover(@RequestBody Map<String, Object> body) { return Result.ok("交接班记录已保存", careService.saveHandover(body)); }

    @GetMapping("/schedules")
    public Result<List<Map<String, Object>>> schedules(@RequestParam(required = false) String workDate) { return Result.ok(careService.schedules(workDate)); }

    @RequirePerm("ops:schedule:manage")
    @PostMapping("/schedules")
    public Result<Map<String, Object>> saveSchedule(@RequestBody Map<String, Object> body) { return Result.ok("排班成功", careService.saveSchedule(body)); }

    @RequirePerm("ops:schedule:manage")
    @DeleteMapping("/schedules/{id}")
    public Result<Void> deleteSchedule(@PathVariable Integer id) { careService.deleteSchedule(id); return Result.ok("排班已删除", null); }

    @GetMapping("/staff-options")
    public Result<List<Map<String, Object>>> staffOptions() { return Result.ok(careService.staffOptions()); }

    // ===================== 价格、合同、家属授权与知情同意 =====================
    @GetMapping("/price-rules")
    public Result<List<Map<String, Object>>> priceRules() { return Result.ok(careService.priceRules()); }

    @RequirePerm("ops:price:manage")
    @PostMapping("/price-rules")
    public Result<Map<String, Object>> savePriceRule(@RequestBody Map<String, Object> body) { return Result.ok("价目规则保存成功", careService.savePriceRule(body)); }

    @PostMapping("/fee-quote")
    public Result<Map<String, Object>> quote(@RequestBody Map<String, Object> body) { return Result.ok(careService.quote(body)); }

    @GetMapping("/contracts")
    public Result<List<Map<String, Object>>> contracts(@RequestParam(required = false) String customerName, @RequestParam(required = false) String status) { return Result.ok(careService.contracts(customerName, status)); }

    @RequirePerm("ops:contract:manage")
    @PostMapping("/contracts")
    public Result<Map<String, Object>> saveContract(@RequestBody Map<String, Object> body) { return Result.ok("合同保存成功", careService.saveContract(body)); }

    @RequirePerm("ops:contract:manage")
    @PutMapping("/contracts/{id}/renew")
    public Result<Map<String, Object>> renewContract(@PathVariable Integer id, @RequestBody Map<String, Object> body) { return Result.ok("合同续签成功", careService.renewContract(id, body)); }

    @GetMapping("/family-contacts")
    public Result<List<Map<String, Object>>> familyContacts(@RequestParam(required = false) Integer customerId) { return Result.ok(careService.familyContacts(customerId)); }

    @RequirePerm("ops:contact:manage")
    @PostMapping("/family-contacts")
    public Result<Map<String, Object>> saveFamilyContact(@RequestBody Map<String, Object> body) { return Result.ok("家属绑定成功", careService.saveFamilyContact(body)); }

    @RequirePerm("ops:contact:manage")
    @PutMapping("/family-contacts/{id}")
    public Result<Map<String, Object>> updateFamilyContact(@PathVariable Integer id, @RequestBody Map<String, Object> body) { return Result.ok("家属授权已更新", careService.updateFamilyContact(id, body)); }

    @RequirePerm("ops:contact:manage")
    @DeleteMapping("/family-contacts/{id}")
    public Result<Void> deleteFamilyContact(@PathVariable Integer id) { careService.deleteFamilyContact(id); return Result.ok("家属绑定已解除", null); }

    @GetMapping("/consents")
    public Result<List<Map<String, Object>>> consents(@RequestParam(required = false) String customerName, @RequestParam(required = false) String status) { return Result.ok(careService.consents(customerName, status)); }

    @RequirePerm("ops:consent:manage")
    @PostMapping("/consents")
    public Result<Map<String, Object>> saveConsent(@RequestBody Map<String, Object> body) { return Result.ok("知情同意书保存成功", careService.saveConsent(body)); }

    @GetMapping("/visit-restrictions")
    public Result<List<Map<String, Object>>> visitRestrictions(@RequestParam(required = false) Integer customerId) { return Result.ok(careService.visitRestrictions(customerId)); }

    @RequirePerm("ops:visit_restriction:manage")
    @PostMapping("/visit-restrictions")
    public Result<Map<String, Object>> saveVisitRestriction(@RequestBody Map<String, Object> body) { return Result.ok("探视限制已设置", careService.saveVisitRestriction(body)); }

    @RequirePerm("ops:visit_restriction:manage")
    @PutMapping("/visit-restrictions/{id}/release")
    public Result<Map<String, Object>> releaseVisitRestriction(@PathVariable Integer id) { return Result.ok("探视限制已解除", careService.releaseVisitRestriction(id)); }

    @GetMapping("/notifications")
    public Result<List<Map<String, Object>>> notifications(@RequestParam(required = false) Integer customerId) { return Result.ok(careService.notifications(customerId)); }

    @GetMapping("/tickets")
    public Result<List<Map<String, Object>>> tickets(@RequestParam(required = false) String status, @RequestParam(required = false) String customerName) { return Result.ok(careService.tickets(status, customerName)); }

    @RequirePerm("ops:ticket:followup")
    @PutMapping("/tickets/{id}/followup")
    public Result<Map<String, Object>> followUp(@PathVariable Integer id, @RequestBody Map<String, Object> body) { return Result.ok("回访记录已保存", careService.followUpTicket(id, body)); }

    // ===================== 设备、物资、应急、离线与备份 =====================
    @GetMapping("/devices")
    public Result<List<Map<String, Object>>> devices(@RequestParam(required = false) String name) { return Result.ok(supportService.devices(name)); }

    @RequirePerm("ops:device:manage")
    @PostMapping("/devices")
    public Result<Map<String, Object>> saveDevice(@RequestBody Map<String, Object> body) { return Result.ok("设备保存成功", supportService.saveDevice(body)); }

    @GetMapping("/device-loans")
    public Result<List<Map<String, Object>>> loans(@RequestParam(required = false) String status) { return Result.ok(supportService.loans(status)); }

    @RequirePerm("ops:device:manage")
    @PostMapping("/device-loans")
    public Result<Map<String, Object>> loanDevice(@RequestBody Map<String, Object> body) { return Result.ok("设备借出成功", supportService.loanDevice(body)); }

    @RequirePerm("ops:device:manage")
    @PutMapping("/device-loans/{id}/return")
    public Result<Map<String, Object>> returnLoan(@PathVariable Integer id) { return Result.ok("设备已归还", supportService.returnLoan(id)); }

    @GetMapping("/belongings")
    public Result<List<Map<String, Object>>> belongings(@RequestParam(required = false) Integer customerId) { return Result.ok(supportService.belongings(customerId)); }

    @RequirePerm("ops:belonging:manage")
    @PostMapping("/belongings")
    public Result<Map<String, Object>> saveBelonging(@RequestBody Map<String, Object> body) { return Result.ok("个人物品登记成功", supportService.saveBelonging(body)); }

    @RequirePerm("ops:belonging:manage")
    @PutMapping("/belongings/{id}/status")
    public Result<Map<String, Object>> updateBelonging(@PathVariable Integer id, @RequestBody Map<String, Object> body) { return Result.ok("物品状态已更新", supportService.updateBelongingStatus(id, body)); }

    @GetMapping("/personal-medicines")
    public Result<List<Map<String, Object>>> personalMedicines(@RequestParam(required = false) Integer customerId) { return Result.ok(supportService.personalMedicines(customerId)); }

    @RequirePerm("ops:personal_med:manage")
    @PostMapping("/personal-medicines")
    public Result<Map<String, Object>> savePersonalMedicine(@RequestBody Map<String, Object> body) { return Result.ok("自带药登记成功", supportService.savePersonalMedicine(body)); }

    @RequirePerm("ops:personal_med:manage")
    @PutMapping("/personal-medicines/{id}/status")
    public Result<Map<String, Object>> updatePersonalMedicine(@PathVariable Integer id, @RequestBody Map<String, Object> body) { return Result.ok("自带药状态已更新", supportService.updatePersonalMedicineStatus(id, body)); }

    @GetMapping("/emergency-plans")
    public Result<List<Map<String, Object>>> emergencyPlans() { return Result.ok(supportService.emergencyPlans()); }

    @RequirePerm("ops:emergency:manage")
    @PostMapping("/emergency-plans")
    public Result<Map<String, Object>> saveEmergencyPlan(@RequestBody Map<String, Object> body) { return Result.ok("应急预案保存成功", supportService.saveEmergencyPlan(body)); }

    @GetMapping("/emergency-drills")
    public Result<List<Map<String, Object>>> drills() { return Result.ok(supportService.drills()); }

    @RequirePerm("ops:emergency:manage")
    @PostMapping("/emergency-drills")
    public Result<Map<String, Object>> saveDrill(@RequestBody Map<String, Object> body) { return Result.ok("演练记录保存成功", supportService.saveDrill(body)); }

    @GetMapping("/emergency-supplies")
    public Result<List<Map<String, Object>>> supplies() { return Result.ok(supportService.supplies()); }

    @RequirePerm("ops:emergency:manage")
    @PostMapping("/emergency-supplies")
    public Result<Map<String, Object>> saveSupply(@RequestBody Map<String, Object> body) { return Result.ok("应急物资保存成功", supportService.saveSupply(body)); }

    @GetMapping("/emergency-events")
    public Result<List<Map<String, Object>>> emergencyEvents(@RequestParam(required = false) String status) { return Result.ok(supportService.emergencyEvents(status)); }

    @RequirePerm("ops:emergency:manage")
    @PostMapping("/emergency-events")
    public Result<Map<String, Object>> saveEmergencyEvent(@RequestBody Map<String, Object> body) { return Result.ok("应急事件已上报", supportService.saveEmergencyEvent(body)); }

    @RequirePerm("ops:emergency:manage")
    @PutMapping("/emergency-events/{id}/close")
    public Result<Map<String, Object>> closeEmergencyEvent(@PathVariable Integer id, @RequestBody Map<String, Object> body) { return Result.ok("应急事件已结束", supportService.closeEmergencyEvent(id, body)); }

    @GetMapping("/offline-records")
    public Result<List<Map<String, Object>>> offlineRecords() { return Result.ok(supportService.offlineRecords()); }

    @PostMapping("/offline-records")
    public Result<Map<String, Object>> saveOfflineRecord(@RequestBody Map<String, Object> body) {
        throw new BusinessException(410, "离线补录手工入口已冻结：无真实离线能力前不再提供手工台账录入");
    }

    @PutMapping("/offline-records/{id}/sync")
    public Result<Map<String, Object>> syncOfflineRecord(@PathVariable Integer id) {
        throw new BusinessException(410, "离线补录手工入口已冻结");
    }

    @GetMapping("/backup-records")
    public Result<List<Map<String, Object>>> backupRecords() { return Result.ok(supportService.backupRecords()); }

    @PostMapping("/backup-records")
    public Result<Map<String, Object>> createBackup(@RequestBody(required = false) Map<String, Object> body) {
        throw new BusinessException(410, "备份记录手工入口已冻结：备份记录由运维备份脚本执行后自动写入");
    }

    @PutMapping("/backup-records/{id}/restore-test")
    public Result<Map<String, Object>> testRestore(@PathVariable Integer id) {
        throw new BusinessException(410, "备份恢复演练手工入口已冻结");
    }

    // ===================== 预警中心与运营分析 =====================
    @GetMapping("/alerts")
    public Result<List<Map<String, Object>>> alerts() { return Result.ok(insightService.alerts()); }

    @GetMapping("/analytics")
    public Result<Map<String, Object>> analytics() { return Result.ok(insightService.analytics()); }
}
