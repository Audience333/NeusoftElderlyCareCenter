package com.neusoft.elderlycare.controller;

import com.neusoft.elderlycare.common.Result;
import com.neusoft.elderlycare.dto.LoginRequest;
import com.neusoft.elderlycare.service.AuthService;
import com.neusoft.elderlycare.service.OperationLogService;
import com.neusoft.elderlycare.util.UserContext;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 登录鉴权：登录（失败锁定 + 登录审计）、当前用户、登出、修改密码
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final OperationLogService operationLogService;

    public AuthController(AuthService authService, OperationLogService operationLogService) {
        this.authService = authService;
        this.operationLogService = operationLogService;
    }

    @PostMapping("/login")
    public Result<Map<String, Object>> login(@RequestBody LoginRequest request, HttpServletRequest http) {
        Map<String, Object> data = authService.login(request.getUsername(), request.getPassword());
        Object user = data.get("user");
        if (user instanceof com.neusoft.elderlycare.entity.User u) {
            operationLogService.recordEvent(u.getId(), u.getUsername(), u.getNickname(), u.getRoleId(),
                    "LOGIN", "POST", "/api/auth/login", "登录成功", 200, http.getRemoteAddr());
        }
        return Result.ok("登录成功", data);
    }

    @GetMapping("/me")
    public Result<Map<String, Object>> me() {
        return Result.ok(authService.currentUser(UserContext.require().getId()));
    }

    @PostMapping("/logout")
    public Result<Void> logout(HttpServletRequest http) {
        UserContext.LoginUser user = UserContext.get();
        if (user != null) {
            operationLogService.recordEvent(user.getId(), user.getUsername(), user.getNickname(), user.getRoleId(),
                    "LOGOUT", "POST", "/api/auth/logout", "退出登录", 200, http.getRemoteAddr());
        }
        return Result.ok();
    }

    @PostMapping("/change-password")
    public Result<Void> changePassword(@RequestBody Map<String, Object> body, HttpServletRequest http) {
        UserContext.LoginUser user = UserContext.require();
        String oldPassword = body.get("oldPassword") == null ? null : String.valueOf(body.get("oldPassword"));
        String newPassword = body.get("newPassword") == null ? null : String.valueOf(body.get("newPassword"));
        authService.changePassword(user.getId(), oldPassword, newPassword);
        operationLogService.recordEvent(user.getId(), user.getUsername(), user.getNickname(), user.getRoleId(),
                "WRITE", "POST", "/api/auth/change-password", "修改本人密码", 200, http.getRemoteAddr());
        return Result.ok("密码修改成功，请妥善保管新密码", null);
    }
}
