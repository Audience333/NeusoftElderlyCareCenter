package com.neusoft.elderlycare.controller;

import com.neusoft.elderlycare.common.Result;
import com.neusoft.elderlycare.service.DietService;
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
 * 营养师/膳食管理员接口（角色 7）
 */
@RestController
@RequestMapping("/api/diet")
public class DietController {

    private final DietService dietService;

    public DietController(DietService dietService) {
        this.dietService = dietService;
    }

    @GetMapping("/customers")
    public Result<List<Map<String, Object>>> customers() {
        return Result.ok(dietService.customers());
    }

    @GetMapping("/preferences")
    public Result<List<Map<String, Object>>> preferences(@RequestParam(required = false) String customerName) {
        return Result.ok(dietService.preferences(customerName));
    }

    @PostMapping("/preferences")
    public Result<Map<String, Object>> savePreference(@RequestBody Map<String, Object> body) {
        return Result.ok("饮食偏好保存成功", dietService.savePreference(body));
    }

    @GetMapping("/foods")
    public Result<List<Map<String, Object>>> foods(@RequestParam(required = false) String name,
                                                   @RequestParam(required = false) String type) {
        return Result.ok(dietService.foods(name, type));
    }

    @PostMapping("/foods")
    public Result<Map<String, Object>> saveFood(@RequestBody Map<String, Object> body) {
        return Result.ok("食品保存成功", dietService.saveFood(body));
    }

    @DeleteMapping("/foods/{id}")
    public Result<Void> deleteFood(@PathVariable Integer id) {
        dietService.deleteFood(id);
        return Result.ok("食品已删除", null);
    }

    @GetMapping("/meals")
    public Result<List<Map<String, Object>>> meals(@RequestParam(required = false) String weekDay,
                                                   @RequestParam(required = false) Integer mealType) {
        return Result.ok(dietService.meals(weekDay, mealType));
    }

    @PostMapping("/meals")
    public Result<Map<String, Object>> saveMeal(@RequestBody Map<String, Object> body) {
        return Result.ok("膳食记录保存成功", dietService.saveMeal(body));
    }

    @DeleteMapping("/meals/{id}")
    public Result<Void> deleteMeal(@PathVariable Integer id) {
        dietService.deleteMeal(id);
        return Result.ok("膳食记录已移除", null);
    }
}
