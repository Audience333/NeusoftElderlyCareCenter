package com.neusoft.elderlycare.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.neusoft.elderlycare.common.BusinessException;
import com.neusoft.elderlycare.entity.Menu;
import com.neusoft.elderlycare.entity.Role;
import com.neusoft.elderlycare.entity.RoleMenu;
import com.neusoft.elderlycare.entity.User;
import com.neusoft.elderlycare.mapper.MenuMapper;
import com.neusoft.elderlycare.mapper.RoleMapper;
import com.neusoft.elderlycare.mapper.RoleMenuMapper;
import com.neusoft.elderlycare.mapper.UserMapper;
import com.neusoft.elderlycare.util.JwtUtil;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class AuthService {

    private static final int MAX_FAILS = 5;
    private static final long LOCK_MINUTES = 15;

    private final UserMapper userMapper;
    private final RoleMapper roleMapper;
    private final MenuMapper menuMapper;
    private final RoleMenuMapper roleMenuMapper;
    private final JwtUtil jwtUtil;
    private final PasswordService passwordService;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final java.util.concurrent.ConcurrentHashMap<String, int[]> attempts = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.concurrent.ConcurrentHashMap<String, Long> lockedUntil = new java.util.concurrent.ConcurrentHashMap<>();

    public AuthService(UserMapper userMapper, RoleMapper roleMapper, MenuMapper menuMapper,
                       RoleMenuMapper roleMenuMapper, JwtUtil jwtUtil, PasswordService passwordService,
                       org.springframework.jdbc.core.JdbcTemplate jdbc) {
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
        this.menuMapper = menuMapper;
        this.roleMenuMapper = roleMenuMapper;
        this.jwtUtil = jwtUtil;
        this.passwordService = passwordService;
        this.jdbc = jdbc;
    }

    public Map<String, Object> login(String username, String password) {
        if (!StringUtils.hasText(username) || !StringUtils.hasText(password)) {
            throw new BusinessException(400, "请输入登录编码和登录密码");
        }
        String name = username.trim();
        Long until = lockedUntil.get(name);
        if (until != null && until > System.currentTimeMillis()) {
            long mins = Math.max(1, (until - System.currentTimeMillis()) / 60000 + 1);
            throw new BusinessException(423, "密码连续错误次数过多，账号已锁定，请约 " + mins + " 分钟后再试或联系管理员重置密码");
        }
        if (until != null) {
            lockedUntil.remove(name);
            attempts.remove(name);
        }
        User user = userMapper.selectOne(new LambdaQueryWrapper<User>()
                .eq(User::getUsername, name)
                .eq(User::getIsDeleted, 0)
                .last("limit 1"));
        if (user == null || !passwordService.matches(password, user.getPassword())) {
            int fails = attempts.computeIfAbsent(name, k -> new int[]{0})[0] + 1;
            attempts.get(name)[0] = fails;
            if (fails >= MAX_FAILS) {
                lockedUntil.put(name, System.currentTimeMillis() + LOCK_MINUTES * 60_000L);
                attempts.remove(name);
                throw new BusinessException(423, "密码连续错误 " + MAX_FAILS + " 次，账号已锁定 " + LOCK_MINUTES + " 分钟");
            }
            throw new BusinessException(401, "登录编码或登录密码错误（还可尝试 " + (MAX_FAILS - fails) + " 次）");
        }
        if (user.getExpireTime() != null && user.getExpireTime().isBefore(java.time.LocalDateTime.now())) {
            throw new BusinessException(401, "账号已过期，请联系管理员");
        }
        attempts.remove(name);
        lockedUntil.remove(name);
        if (!passwordService.isHashed(user.getPassword())) {
            jdbc.update("UPDATE `user` SET password = ? WHERE id = ?", passwordService.hash(password), user.getId());
        }
        String token = jwtUtil.generateToken(user.getId(), user.getUsername());
        Map<String, Object> result = buildUserInfo(user);
        result.put("token", token);
        return result;
    }

    /** 本人修改密码 */
    public void changePassword(Integer userId, String oldPassword, String newPassword) {
        if (!StringUtils.hasText(oldPassword) || !StringUtils.hasText(newPassword)) {
            throw new BusinessException(400, "请输入原密码和新密码");
        }
        User user = userMapper.selectById(userId);
        if (user == null || user.getIsDeleted() == null || user.getIsDeleted() != 0) throw new BusinessException(401, "账号不存在或已被禁用");
        if (!passwordService.matches(oldPassword, user.getPassword())) throw new BusinessException(400, "原密码不正确");
        if (!passwordService.isStrong(newPassword)) throw new BusinessException(400, "新密码至少 8 位，且需要同时包含字母和数字");
        if (oldPassword.equals(newPassword)) throw new BusinessException(400, "新密码不能与原密码相同");
        jdbc.update("UPDATE `user` SET password = ?, must_change_password = 0 WHERE id = ?", passwordService.hash(newPassword), userId);
    }

    /** 管理员重置密码后解除登录失败锁定 */
    public void clearLoginLock(String username) {
        if (username != null) {
            attempts.remove(username);
            lockedUntil.remove(username);
        }
    }

    public boolean mustChangePassword(Integer userId) {
        Integer v = jdbc.queryForObject("SELECT must_change_password FROM `user` WHERE id = ?", Integer.class, userId);
        return v != null && v == 1;
    }

    public Map<String, Object> currentUser(Integer userId) {
        User user = userMapper.selectById(userId);
        if (user == null || user.getIsDeleted() == null || user.getIsDeleted() != 0) {
            throw new BusinessException(401, "账号不存在或已被禁用");
        }
        return buildUserInfo(user);
    }

    private Map<String, Object> buildUserInfo(User user) {
        Role role = roleMapper.selectById(user.getRoleId());
        String roleName = role == null ? "" : role.getName();
        user.setPassword(null);
        user.setRoleName(roleName);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("user", user);
        result.put("roleName", roleName);
        result.put("menus", buildMenus(user.getRoleId()));
        String flags = user.getPortalFlags();
        boolean portal = Integer.valueOf(3).equals(user.getRoleId()) || Integer.valueOf(13).equals(user.getRoleId());
        if (portal && (flags == null || flags.isBlank())) flags = UserService.defaultFlags(user.getRoleId());
        result.put("portalFlags", portal && flags != null && !flags.isBlank() ? java.util.List.of(flags.split(",")) : java.util.List.of());
        try {
            Integer flag = jdbc.queryForObject("SELECT must_change_password FROM `user` WHERE id = ?", Integer.class, user.getId());
            result.put("mustChangePassword", flag != null && flag == 1);
        } catch (Exception ignored) {
            result.put("mustChangePassword", false);
        }
        return result;
    }

    /**
     * 根据角色菜单关联构建菜单树（rolemenu 中配置了哪些一级菜单，就展示哪些菜单及其子菜单）
     */
    public List<Menu> buildMenus(Integer roleId) {
        List<Menu> allMenus = menuMapper.selectList(null);
        Map<Integer, Menu> menuMap = new LinkedHashMap<>();
        Map<Integer, List<Menu>> childrenByParent = new HashMap<>();
        for (Menu menu : allMenus) {
            menu.setChildren(new ArrayList<>());
            menuMap.put(menu.getId(), menu);
            childrenByParent.computeIfAbsent(menu.getParentId() == null ? 0 : menu.getParentId(), k -> new ArrayList<>())
                    .add(menu);
        }
        List<RoleMenu> roleMenus = roleMenuMapper.selectList(new LambdaQueryWrapper<RoleMenu>()
                .eq(RoleMenu::getRoleId, roleId));
        Set<Integer> allowed = new HashSet<>();
        List<Integer> selectedRoots = new ArrayList<>();
        for (RoleMenu rm : roleMenus) {
            if (rm.getMenu() != null && menuMap.containsKey(rm.getMenu())) {
                selectedRoots.add(rm.getMenu());
            }
        }
        // 递归收集选中菜单及其所有后代
        List<Integer> queue = new ArrayList<>(selectedRoots);
        for (int i = 0; i < queue.size(); i++) {
            Integer id = queue.get(i);
            if (!allowed.add(id)) {
                continue;
            }
            for (Menu child : childrenByParent.getOrDefault(id, List.of())) {
                queue.add(child.getId());
            }
        }
        List<Menu> roots = new ArrayList<>();
        for (Integer id : allowed) {
            Menu menu = menuMap.get(id);
            Integer parentId = menu.getParentId();
            if (parentId == null || parentId == 0 || !allowed.contains(parentId)) {
                roots.add(menu);
            } else {
                Menu parent = menuMap.get(parentId);
                parent.getChildren().add(menu);
            }
        }
        roots.sort(Comparator.comparingInt((Menu m) -> parseIndex(m.getMenusIndex())).thenComparing(Menu::getId));
        for (Menu root : roots) {
            sortChildren(root);
        }
        return roots;
    }

    private void sortChildren(Menu menu) {
        if (menu.getChildren() == null || menu.getChildren().isEmpty()) {
            return;
        }
        menu.getChildren().sort(Comparator.comparing(Menu::getId));
        for (Menu child : menu.getChildren()) {
            sortChildren(child);
        }
    }

    private int parseIndex(String index) {
        try {
            return index == null ? Integer.MAX_VALUE : Integer.parseInt(index.trim());
        } catch (NumberFormatException e) {
            return Integer.MAX_VALUE;
        }
    }
}
