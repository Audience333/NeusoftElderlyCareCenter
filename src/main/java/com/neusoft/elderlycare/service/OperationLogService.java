package com.neusoft.elderlycare.service;

import com.neusoft.elderlycare.util.UserContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * 操作日志记录（用于质量/审计角色，后续阶段直接复用）
 */
@Service
public class OperationLogService {

    private static final Logger log = LoggerFactory.getLogger(OperationLogService.class);

    private final JdbcTemplate jdbc;

    public OperationLogService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void record(HttpServletRequest request, HttpServletResponse response, long costMs) {
        String method = request.getMethod();
        if ("GET".equalsIgnoreCase(method) || "OPTIONS".equalsIgnoreCase(method)) {
            return;
        }
        try {
            UserContext.LoginUser user = UserContext.get();
            if (user == null) {
                return;
            }
            String path = request.getRequestURI();
            String module = resolveModule(path);
            String roleName = jdbc.queryForList("SELECT name FROM role WHERE id = ?", String.class, user.getRoleId())
                    .stream().findFirst().orElse("");
            String query = request.getQueryString();
            if (query != null && query.length() > 500) {
                query = query.substring(0, 500);
            }
            jdbc.update("INSERT INTO operation_log(user_id, username, nickname, role_id, role_name, method, path, module, query_string, status, ip) VALUES(?,?,?,?,?,?,?,?,?,?,?)",
                    user.getId(), user.getUsername(), user.getNickname(), user.getRoleId(), roleName,
                    method, path, module, query, response.getStatus(), request.getRemoteAddr());
        } catch (Exception e) {
            log.warn("记录操作日志失败: {}", e.getMessage());
        }
    }

    private String resolveModule(String path) {
        String[] parts = path.split("/");
        if (parts.length >= 3) {
            String prefix = parts[2];
            return switch (prefix) {
                case "admin" -> "管理员业务";
                case "health" -> "健康管家";
                case "family" -> "家属端";
                case "nurse" -> "护理工作台";
                case "director" -> "运营管理";
                case "reception" -> "前台客服";
                default -> prefix;
            };
        }
        return "系统";
    }
}
