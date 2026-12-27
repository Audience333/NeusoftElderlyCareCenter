package com.neusoft.elderlycare.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.neusoft.elderlycare.common.Result;
import com.neusoft.elderlycare.entity.User;
import com.neusoft.elderlycare.mapper.UserMapper;
import com.neusoft.elderlycare.service.OperationLogService;
import com.neusoft.elderlycare.util.JwtUtil;
import com.neusoft.elderlycare.util.UserContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Set;

/**
 * 登录鉴权拦截器：校验 JWT、账号状态及有效期，并按接口前缀做角色隔离
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    private final JwtUtil jwtUtil;
    private final UserMapper userMapper;
    private final ObjectMapper objectMapper;
    private final OperationLogService operationLogService;
    private final com.neusoft.elderlycare.service.PermissionService permissionService;

    public AuthInterceptor(JwtUtil jwtUtil, UserMapper userMapper, ObjectMapper objectMapper,
                           OperationLogService operationLogService,
                           com.neusoft.elderlycare.service.PermissionService permissionService) {
        this.jwtUtil = jwtUtil;
        this.userMapper = userMapper;
        this.objectMapper = objectMapper;
        this.operationLogService = operationLogService;
        this.permissionService = permissionService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String header = request.getHeader("Authorization");
        String token = null;
        if (header != null && header.startsWith("Bearer ")) {
            token = header.substring(7).trim();
        }
        if (token == null || token.isBlank()) {
            writeError(response, 401, "未登录或登录已过期");
            return false;
        }
        try {
            Integer userId = jwtUtil.parseUserId(token);
            User user = userMapper.selectById(userId);
            if (user == null || user.getIsDeleted() == null || user.getIsDeleted() != 0) {
                writeError(response, 401, "账号不存在或已被禁用");
                return false;
            }
            if (user.getExpireTime() != null && user.getExpireTime().isBefore(LocalDateTime.now())) {
                writeError(response, 401, "账号已过期，请联系管理员");
                return false;
            }
            UserContext.set(new UserContext.LoginUser(user.getId(), user.getUsername(), user.getNickname(), user.getRoleId()));
            String path = request.getRequestURI();
            String denied = checkRolePath(path, user.getRoleId());
            if (denied != null) {
                writeError(response, 403, denied);
                return false;
            }
            if (handler instanceof org.springframework.web.method.HandlerMethod hm) {
                com.neusoft.elderlycare.security.RequirePerm perm =
                        org.springframework.core.annotation.AnnotatedElementUtils.findMergedAnnotation(hm.getMethod(), com.neusoft.elderlycare.security.RequirePerm.class);
                if (perm == null) {
                    perm = org.springframework.core.annotation.AnnotatedElementUtils.findMergedAnnotation(hm.getBeanType(), com.neusoft.elderlycare.security.RequirePerm.class);
                }
                if (perm != null && !permissionService.has(user.getRoleId(), perm.value())) {
                    writeError(response, 403, "无权限执行该操作（需要权限：" + perm.value() + "）");
                    return false;
                }
            }
            return true;
        } catch (com.neusoft.elderlycare.common.BusinessException e) {
            writeError(response, e.getCode(), e.getMessage());
            return false;
        }
    }

    private String checkRolePath(String path, Integer roleId) {
        if (path.startsWith("/api/admin/") && !Integer.valueOf(1).equals(roleId)) {
            return "无权限访问，该功能仅系统管理员可用";
        }
        if (path.startsWith("/api/health/") && !Integer.valueOf(2).equals(roleId)) {
            return "无权限访问，该功能仅健康管家可用";
        }
        if (path.startsWith("/api/family/") && !Set.of(3, 13).contains(roleId)) {
            return "无权限访问，该功能仅家属/老人账号可用";
        }
        if (path.startsWith("/api/nurse/") && !Integer.valueOf(4).equals(roleId)) {
            return "无权限访问，该功能仅护士/护士长可用";
        }
        if (path.startsWith("/api/director/") && !Integer.valueOf(5).equals(roleId)) {
            return "无权限访问，该功能仅院长/运营主管可用";
        }
        if (path.startsWith("/api/reception/") && !Integer.valueOf(6).equals(roleId)) {
            return "无权限访问，该功能仅前台/客服可用";
        }
        if (path.startsWith("/api/diet/") && !Integer.valueOf(7).equals(roleId)) {
            return "无权限访问，该功能仅营养师/膳食管理员可用";
        }
        if (path.startsWith("/api/finance/") && !Integer.valueOf(8).equals(roleId)) {
            return "无权限访问，该功能仅财务/收费员可用";
        }
        if (path.startsWith("/api/assessor/") && !Integer.valueOf(9).equals(roleId)) {
            return "无权限访问，该功能仅入住评估师/销售顾问可用";
        }
        if (path.startsWith("/api/pharmacist/") && !Integer.valueOf(10).equals(roleId)) {
            return "无权限访问，该功能仅药房/用药管理员可用";
        }
        if (path.startsWith("/api/audit/") && !Integer.valueOf(11).equals(roleId)) {
            return "无权限访问，该功能仅质量/审计/感控员可用";
        }
        if (path.startsWith("/api/volunteer/") && !Integer.valueOf(12).equals(roleId)) {
            return "无权限访问，该功能仅志愿者/活动人员可用";
        }
        if (path.startsWith("/api/ops/") && !Set.of(1, 4, 5, 6, 8, 11, 14).contains(roleId)) {
            return "无权限访问，该功能仅运营管理/护理/前台/财务/审计/后勤角色可用";
        }
        return null;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        try {
            operationLogService.record(request, response, 0);
        } finally {
            UserContext.clear();
        }
    }

    private void writeError(HttpServletResponse response, int code, String msg) throws Exception {
        response.setStatus(code);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write(objectMapper.writeValueAsString(Result.fail(code, msg)));
    }
}
