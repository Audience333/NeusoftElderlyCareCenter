package com.neusoft.elderlycare.controller;

import com.neusoft.elderlycare.common.Result;
import com.neusoft.elderlycare.dto.BedDetailsUpdateRequest;
import com.neusoft.elderlycare.dto.BedSwapRequest;
import com.neusoft.elderlycare.entity.Bed;
import com.neusoft.elderlycare.entity.BedDetails;
import com.neusoft.elderlycare.service.BedService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 系统管理员：床位管理
 */
@RestController
@RequestMapping("/api/admin")
public class BedController {

    private final BedService bedService;

    public BedController(BedService bedService) {
        this.bedService = bedService;
    }

    @GetMapping("/beds/map")
    public Result<Map<String, Object>> bedMap(@RequestParam(required = false) String floor) {
        return Result.ok(bedService.getBedMap(floor));
    }

    @GetMapping("/rooms")
    public Result<List<Map<String, Object>>> rooms() {
        return Result.ok(bedService.listRoomsGrouped());
    }

    @GetMapping("/rooms/{roomNo}/beds")
    public Result<List<Bed>> vacantBeds(@PathVariable Integer roomNo) {
        return Result.ok(bedService.listVacantBeds(roomNo));
    }

    @GetMapping("/bed-details")
    public Result<List<BedDetails>> listBedDetails(
            @RequestParam(required = false) String customerName,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) String status) {
        return Result.ok(bedService.listBedDetails(customerName, startDate, status));
    }

    @PutMapping("/bed-details/{id}")
    public Result<BedDetails> updateBedDetails(@PathVariable Integer id,
                                               @RequestBody BedDetailsUpdateRequest request) {
        return Result.ok("床位结束时间修改成功", bedService.updateBedDetailsEndDate(id, request.getEndDate()));
    }

    @PostMapping("/bed-details/swap")
    public Result<BedDetails> swapBed(@RequestBody BedSwapRequest request) {
        return Result.ok("床位调换成功", bedService.swapBed(request.getCustomerId(), request.getNewBedId()));
    }
}
