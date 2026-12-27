package com.neusoft.elderlycare.service;

import com.neusoft.elderlycare.common.BusinessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 基于 permission / role_permission 表的动作级权限服务（读多写少，内存缓存）。
 */
@Service
public class PermissionService {

    private final JdbcTemplate jdbc;
    private volatile Map<Integer, Set<String>> cache;

    public PermissionService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean has(Integer roleId, String code) {
        if (roleId == null || code == null) {
            return false;
        }
        return permissionsOf(roleId).contains(code);
    }

    public Set<String> permissionsOf(Integer roleId) {
        Map<Integer, Set<String>> snapshot = cache;
        if (snapshot == null) {
            snapshot = load();
            cache = snapshot;
        }
        return snapshot.getOrDefault(roleId, Set.of());
    }

    public void refresh() {
        cache = load();
    }

    public void require(Integer roleId, String code) {
        if (!has(roleId, code)) {
            throw new BusinessException(403, "无权限执行该操作（需要权限：" + code + "）");
        }
    }

    public List<Map<String, Object>> listPermissions() {
        return jdbc.queryForList("SELECT p.id, p.code, p.name, p.type, p.module FROM permission p ORDER BY p.id");
    }

    public List<Map<String, Object>> listRolePermissions(Integer roleId) {
        return jdbc.queryForList("SELECT p.code, p.name, p.module FROM role_permission rp JOIN permission p ON p.id = rp.permission_id WHERE rp.role_id = ? ORDER BY p.id", roleId);
    }

    /** 替换某角色的权限集合（仅系统管理员可用），并刷新缓存 */
    public void saveRolePermissions(Integer roleId, List<String> codes) {
        jdbc.update("DELETE FROM role_permission WHERE role_id = ?", roleId);
        if (codes != null) {
            Set<String> distinct = new HashSet<>(codes);
            for (String code : distinct) {
                List<Integer> ids = jdbc.queryForList("SELECT id FROM permission WHERE code = ?", Integer.class, code);
                if (!ids.isEmpty()) {
                    jdbc.update("INSERT IGNORE INTO role_permission(role_id, permission_id) VALUES(?,?)", roleId, ids.get(0));
                }
            }
        }
        refresh();
    }

    private Map<Integer, Set<String>> load() {
        Map<Integer, Set<String>> map = new HashMap<>();
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT rp.role_id AS roleId, p.code AS code FROM role_permission rp JOIN permission p ON p.id = rp.permission_id");
            for (Map<String, Object> row : rows) {
                Integer roleId = ((Number) row.get("roleId")).intValue();
                map.computeIfAbsent(roleId, k -> new HashSet<>()).add(String.valueOf(row.get("code")));
            }
        } catch (Exception ignored) {
            // 表尚未创建（升级类运行前）时返回空权限
        }
        return map;
    }
}
