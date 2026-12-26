package com.neusoft.elderlycare.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.neusoft.elderlycare.entity.User;
import com.neusoft.elderlycare.mapper.UserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/**
 * 初始化系统管理员：按需求规格说明书初始设置 admin、admin1、admin2，密码与账号相同
 */
@Component
@Order(1)
public class DataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    private final UserMapper userMapper;

    public DataInitializer(UserMapper userMapper) {
        this.userMapper = userMapper;
    }

    @Override
    public void run(String... args) {
        try {
            ensureAdmin("admin", "13800000000");
            ensureAdmin("admin1", "13800000001");
            ensureAdmin("admin2", "13800000002");
        } catch (Exception e) {
            log.warn("初始化内置管理员失败（请确认已导入 yyzx.sql）: {}", e.getMessage());
        }
    }

    private void ensureAdmin(String account, String phone) {
        Long count = userMapper.selectCount(new LambdaQueryWrapper<User>().eq(User::getUsername, account));
        if (count != null && count > 0) {
            return;
        }
        User user = new User();
        LocalDate today = LocalDate.now();
        user.setCreateTime(today);
        user.setCreateBy(0);
        user.setUpdateTime(today);
        user.setUpdateBy(0);
        user.setIsDeleted(0);
        user.setNickname(account);
        user.setUsername(account);
        user.setPassword(account);
        user.setSex(1);
        user.setEmail(account + "@neusoft.com");
        user.setPhoneNumber(phone);
        user.setRoleId(1);
        userMapper.insert(user);
        log.info("已初始化系统管理员账号：{}", account);
    }
}
