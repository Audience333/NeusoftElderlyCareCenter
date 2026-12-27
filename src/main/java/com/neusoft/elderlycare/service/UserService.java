package com.neusoft.elderlycare.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.neusoft.elderlycare.common.BusinessException;
import com.neusoft.elderlycare.dto.UserRequest;
import com.neusoft.elderlycare.entity.Customer;
import com.neusoft.elderlycare.entity.Role;
import com.neusoft.elderlycare.entity.User;
import com.neusoft.elderlycare.mapper.CustomerMapper;
import com.neusoft.elderlycare.mapper.RoleMapper;
import com.neusoft.elderlycare.mapper.UserMapper;
import com.neusoft.elderlycare.util.UserContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
public class UserService {

    private final UserMapper userMapper;
    private final RoleMapper roleMapper;
    private final CustomerMapper customerMapper;
    private final PasswordService passwordService;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final AuthService authService;

    public UserService(UserMapper userMapper, RoleMapper roleMapper, CustomerMapper customerMapper,
                       PasswordService passwordService, org.springframework.jdbc.core.JdbcTemplate jdbc,
                       @org.springframework.context.annotation.Lazy AuthService authService) {
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
        this.customerMapper = customerMapper;
        this.passwordService = passwordService;
        this.jdbc = jdbc;
        this.authService = authService;
    }

    public List<Role> listRoles() {
        return roleMapper.selectList(new LambdaQueryWrapper<Role>()
                .eq(Role::getIsDeleted, 0)
                .orderByAsc(Role::getId));
    }

    public List<User> listUsers(String name, Integer roleId) {
        LambdaQueryWrapper<User> lw = new LambdaQueryWrapper<User>()
                .eq(User::getIsDeleted, 0);
        if (StringUtils.hasText(name)) {
            lw.and(w -> w.like(User::getNickname, name.trim())
                    .or().like(User::getUsername, name.trim())
                    .or().like(User::getPhoneNumber, name.trim()));
        }
        if (roleId != null) {
            lw.eq(User::getRoleId, roleId);
        }
        lw.orderByAsc(User::getId);
        List<User> users = userMapper.selectList(lw);
        Map<Integer, String> roleNames = new HashMap<>();
        for (Role role : roleMapper.selectList(null)) {
            roleNames.put(role.getId(), role.getName());
        }
        for (User user : users) {
            user.setRoleName(roleNames.getOrDefault(user.getRoleId(), ""));
            user.setPassword(null);
        }
        return users;
    }

    public User createUser(UserRequest req) {
        if (req == null) {
            throw new BusinessException(400, "用户信息不能为空");
        }
        if (!StringUtils.hasText(req.getNickname())) {
            throw new BusinessException(400, "真实姓名不能为空");
        }
        if (!StringUtils.hasText(req.getUsername())) {
            throw new BusinessException(400, "系统账号不能为空");
        }
        if (!StringUtils.hasText(req.getPhoneNumber())) {
            throw new BusinessException(400, "电话号码不能为空");
        }
        if (req.getSex() == null || (req.getSex() != 0 && req.getSex() != 1)) {
            throw new BusinessException(400, "请选择正确的性别");
        }
        Role role = validateRole(req.getRoleId());
        String username = req.getUsername().trim();
        Long count = userMapper.selectCount(new LambdaQueryWrapper<User>().eq(User::getUsername, username));
        if (count != null && count > 0) {
            throw new BusinessException(400, "系统账号已存在");
        }
        String phone = req.getPhoneNumber().trim();
        boolean defaultPwd = !StringUtils.hasText(req.getPassword());
        String rawPassword = defaultPwd ? defaultPassword(phone) : req.getPassword();
        Integer operator = UserContext.getUserId();
        LocalDate today = LocalDate.now();

        User user = new User();
        user.setNickname(req.getNickname().trim());
        user.setUsername(username);
        user.setPassword(passwordService.hash(rawPassword));
        user.setSex(req.getSex());
        user.setEmail(req.getEmail());
        user.setPhoneNumber(phone);
        user.setRoleId(role.getId());
        user.setCreateTime(today);
        user.setCreateBy(operator == null ? 0 : operator);
        user.setUpdateTime(today);
        user.setUpdateBy(operator == null ? 0 : operator);
        user.setIsDeleted(0);
        userMapper.insert(user);
        jdbc.update("UPDATE `user` SET must_change_password = ?, account_type = ?, portal_flags = ? WHERE id = ?", defaultPwd ? 1 : 0,
                accountType(role.getId()), StringUtils.hasText(req.getPortalFlags()) ? cleanFlags(req.getPortalFlags()) : defaultFlags(role.getId()), user.getId());
        user.setPassword(null);
        user.setRoleName(role.getName());
        return user;
    }

    @Transactional
    public User updateUser(Integer id, UserRequest req) {
        if (req == null) {
            throw new BusinessException(400, "用户信息不能为空");
        }
        User existing = getActiveUser(id);
        Integer operator = UserContext.getUserId();
        if (StringUtils.hasText(req.getNickname())) {
            existing.setNickname(req.getNickname().trim());
        }
        if (StringUtils.hasText(req.getUsername()) && !req.getUsername().trim().equals(existing.getUsername())) {
            String username = req.getUsername().trim();
            Long count = userMapper.selectCount(new LambdaQueryWrapper<User>()
                    .eq(User::getUsername, username).ne(User::getId, id));
            if (count != null && count > 0) {
                throw new BusinessException(400, "系统账号已存在");
            }
            existing.setUsername(username);
        }
        if (req.getSex() != null) {
            if (req.getSex() != 0 && req.getSex() != 1) {
                throw new BusinessException(400, "请选择正确的性别");
            }
            existing.setSex(req.getSex());
        }
        if (req.getEmail() != null) {
            existing.setEmail(req.getEmail());
        }
        if (StringUtils.hasText(req.getPhoneNumber())) {
            existing.setPhoneNumber(req.getPhoneNumber().trim());
        }
        boolean passwordChanged = StringUtils.hasText(req.getPassword());
        if (passwordChanged) {
            existing.setPassword(passwordService.hash(req.getPassword()));
            jdbc.update("UPDATE `user` SET must_change_password = 1 WHERE id = ?", id);
        }
        Role role = existing.getRoleId() == null ? null : roleMapper.selectById(existing.getRoleId());
        if (req.getRoleId() != null) {
            Role newRole = validateRole(req.getRoleId());
            if (Objects.equals(id, operator) && !Integer.valueOf(1).equals(newRole.getId())) {
                throw new BusinessException(400, "不能修改当前登录管理员的角色");
            }
            if (!Objects.equals(existing.getRoleId(), newRole.getId())) {
                // 不再担任健康管家时，释放其服务对象
                if (Integer.valueOf(2).equals(existing.getRoleId())) {
                    customerMapper.update(null, new LambdaUpdateWrapper<Customer>()
                            .eq(Customer::getUserId, id)
                            .eq(Customer::getIsDeleted, 0)
                            .set(Customer::getUserId, -1));
                }
                existing.setRoleId(newRole.getId());
                role = newRole;
                jdbc.update("UPDATE `user` SET account_type = ?, portal_flags = ? WHERE id = ?", accountType(newRole.getId()),
                        defaultFlags(newRole.getId()), id);
            }
        }
        if (req.getPortalFlags() != null) {
            jdbc.update("UPDATE `user` SET portal_flags = ? WHERE id = ?",
                    StringUtils.hasText(req.getPortalFlags()) ? cleanFlags(req.getPortalFlags()) : defaultFlags(role == null ? null : role.getId()), id);
        }
        existing.setUpdateTime(LocalDate.now());
        existing.setUpdateBy(operator == null ? 0 : operator);
        userMapper.updateById(existing);
        existing.setPassword(null);
        existing.setRoleName(role == null ? "" : role.getName());
        return existing;
    }

    @Transactional
    public void deleteUser(Integer id) {
        Integer operator = UserContext.getUserId();
        if (Objects.equals(id, operator)) {
            throw new BusinessException(400, "不能删除当前登录用户");
        }
        User existing = getActiveUser(id);
        existing.setIsDeleted(1);
        existing.setUpdateTime(LocalDate.now());
        existing.setUpdateBy(operator == null ? 0 : operator);
        userMapper.updateById(existing);
        if (Integer.valueOf(2).equals(existing.getRoleId())) {
            // 健康管家被删除后，其服务客户重新变为无管家状态，历史护理记录不受影响
            customerMapper.update(null, new LambdaUpdateWrapper<Customer>()
                    .eq(Customer::getUserId, id)
                    .eq(Customer::getIsDeleted, 0)
                    .set(Customer::getUserId, -1));
        }
    }

    public User getActiveUser(Integer id) {
        if (id == null) {
            throw new BusinessException(400, "用户ID不能为空");
        }
        User user = userMapper.selectById(id);
        if (user == null || user.getIsDeleted() == null || user.getIsDeleted() != 0) {
            throw new BusinessException(404, "用户不存在或已被删除");
        }
        return user;
    }

    /** 管理员重置密码：生成随机临时密码，首次登录强制修改 */
    public String resetPassword(Integer id) {
        User user = getActiveUser(id);
        String temp = passwordService.tempPassword();
        jdbc.update("UPDATE `user` SET password = ?, must_change_password = 1 WHERE id = ?", passwordService.hash(temp), id);
        authService.clearLoginLock(user.getUsername());
        return temp;
    }

    private String accountType(Integer roleId) {
        if (Integer.valueOf(3).equals(roleId)) return "GUARDIAN";
        if (Integer.valueOf(13).equals(roleId)) return "ELDER";
        return "STAFF";
    }

    /** 门户账号默认功能位：家属/监护人全量，老人本人仅查看/呼叫/评价；员工为空 */
    public static String defaultFlags(Integer roleId) {
        if (Integer.valueOf(3).equals(roleId)) return "view,pay,renew,request,ticket,call,evaluate";
        if (Integer.valueOf(13).equals(roleId)) return "view,call,evaluate";
        return null;
    }

    /** 只保留白名单内的功能位并去重 */
    public static String cleanFlags(String raw) {
        java.util.Set<String> allowed = new java.util.LinkedHashSet<>(java.util.List.of("view", "pay", "renew", "request", "ticket", "call", "evaluate"));
        java.util.LinkedHashSet<String> keep = new java.util.LinkedHashSet<>();
        for (String part : raw.split(",")) {
            String p = part.trim().toLowerCase();
            if (allowed.contains(p)) keep.add(p);
        }
        if (keep.isEmpty()) keep.add("view");
        return String.join(",", keep);
    }

    private Role validateRole(Integer roleId) {
        if (roleId == null) {
            throw new BusinessException(400, "请选择系统角色");
        }
        Role role = roleMapper.selectById(roleId);
        if (role == null || role.getIsDeleted() == null || role.getIsDeleted() != 0) {
            throw new BusinessException(400, "所选系统角色不存在");
        }
        return role;
    }

    private String defaultPassword(String phone) {
        if (phone.length() > 6) {
            return phone.substring(phone.length() - 6);
        }
        return phone;
    }
}
