package com.neusoft.elderlycare;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 东软颐养中心后台管理系统启动类
 */
@SpringBootApplication
@MapperScan("com.neusoft.elderlycare.mapper")
@org.springframework.scheduling.annotation.EnableScheduling
public class ElderlyCareApplication {

    public static void main(String[] args) {
        SpringApplication.run(ElderlyCareApplication.class, args);
    }
}
