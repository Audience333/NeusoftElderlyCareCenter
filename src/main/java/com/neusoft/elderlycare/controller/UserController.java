package com.neusoft.elderlycare.controller;

import com.neusoft.elderlycare.common.Result;
import com.neusoft.elderlycare.dto.UserRequest;
import com.neusoft.elderlycare.entity.Role;
import com.neusoft.elderlycare.entity.User;
import com.neusoft.elderlycare.service.PermissionService;
import com.neusoft.elderlycare.service.UserService;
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
 * 系统管理员：基础数据维护（用户、角色、角色权限）
 */
@RestController
@RequestMapping("/api/admin")
public class UserController {

    private final UserService userService;
    private final PermissionService permissionService;

    public UserController(UserService userService, PermissionService permissionService) {
        this.userService = userService;
        this.permissionService = permissionService;
    }

    @GetMapping("/users")
    public Result<List<User>> listUsers(@RequestParam(required = false) String name,
                                        @RequestParam(required = false) Integer roleId) {
        return Result.ok(userService.listUsers(name, roleId));
    }

    @GetMapping("/roles")
    public Result<List<Role>> listRoles() {
        return Result.ok(userService.listRoles());
    }

    @PostMapping("/users")
    public Result<User> createUser(@RequestBody UserRequest request) {
        return Result.ok("用户添加成功", userService.createUser(request));
    }

    @PutMapping("/users/{id}")
    public Result<User> updateUser(@PathVariable Integer id, @RequestBody UserRequest request) {
        return Result.ok("用户信息修改成功", userService.updateUser(id, request));
    }

    @DeleteMapping("/users/{id}")
    public Result<Void> deleteUser(@PathVariable Integer id) {
        userService.deleteUser(id);
        return Result.ok("用户删除成功", null);
    }

    @PostMapping("/users/{id}/reset-password")
    public Result<Map<String, Object>> resetPassword(@PathVariable Integer id) {
        String temp = userService.resetPassword(id);
        return Result.ok("密码已重置，请将临时密码告知本人，首次登录需修改密码", Map.of("tempPassword", temp));
    }

    @GetMapping("/permissions")
    public Result<List<Map<String, Object>>> permissions() {
        return Result.ok(permissionService.listPermissions());
    }

    @GetMapping("/roles/{roleId}/permissions")
    public Result<List<Map<String, Object>>> rolePermissions(@PathVariable Integer roleId) {
        return Result.ok(permissionService.listRolePermissions(roleId));
    }

    @PutMapping("/roles/{roleId}/permissions")
    public Result<List<Map<String, Object>>> saveRolePermissions(@PathVariable Integer roleId, @RequestBody Map<String, Object> body) {
        permissionService.require(UserContext.require().getRoleId(), "sys:roleperm:manage");
        Object codes = body.get("codes");
        java.util.List<String> list = new java.util.ArrayList<>();
        if (codes instanceof java.util.Collection<?> c) {
            for (Object o : c) list.add(String.valueOf(o));
        }
        permissionService.saveRolePermissions(roleId, list);
        return Result.ok("角色权限已更新", permissionService.listRolePermissions(roleId));
    }
}
