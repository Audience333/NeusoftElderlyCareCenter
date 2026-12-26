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

    private final UserMapper userMapper;
    private final RoleMapper roleMapper;
    private final MenuMapper menuMapper;
    private final RoleMenuMapper roleMenuMapper;
    private final JwtUtil jwtUtil;

    public AuthService(UserMapper userMapper, RoleMapper roleMapper, MenuMapper menuMapper,
                       RoleMenuMapper roleMenuMapper, JwtUtil jwtUtil) {
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
        this.menuMapper = menuMapper;
        this.roleMenuMapper = roleMenuMapper;
        this.jwtUtil = jwtUtil;
    }

    public Map<String, Object> login(String username, String password) {
        if (!StringUtils.hasText(username) || !StringUtils.hasText(password)) {
            throw new BusinessException(400, "请输入登录编码和登录密码");
        }
        User user = userMapper.selectOne(new LambdaQueryWrapper<User>()
                .eq(User::getUsername, username.trim())
                .eq(User::getIsDeleted, 0)
                .last("limit 1"));
        if (user == null || !password.equals(user.getPassword())) {
            throw new BusinessException(401, "登录编码或登录密码错误");
        }
        String token = jwtUtil.generateToken(user.getId(), user.getUsername());
        Map<String, Object> result = buildUserInfo(user);
        result.put("token", token);
        return result;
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
