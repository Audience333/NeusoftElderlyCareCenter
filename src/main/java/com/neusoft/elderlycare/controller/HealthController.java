package com.neusoft.elderlycare.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 服务健康检查接口
 */
@RestController
@RequestMapping("/api")
public class HealthController {

    @GetMapping("/ping")
    public String ping() {
        return "东软颐养中心后台服务已启动";
    }
}
