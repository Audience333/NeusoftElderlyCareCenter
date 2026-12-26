package com.neusoft.elderlycare.util;

/**
 * 当前登录用户上下文
 */
public class UserContext {

    public static class LoginUser {
        private final Integer id;
        private final String username;
        private final String nickname;
        private final Integer roleId;

        public LoginUser(Integer id, String username, String nickname, Integer roleId) {
            this.id = id;
            this.username = username;
            this.nickname = nickname;
            this.roleId = roleId;
        }

        public Integer getId() {
            return id;
        }

        public String getUsername() {
            return username;
        }

        public String getNickname() {
            return nickname;
        }

        public Integer getRoleId() {
            return roleId;
        }
    }

    private static final ThreadLocal<LoginUser> HOLDER = new ThreadLocal<>();

    public static void set(LoginUser user) {
        HOLDER.set(user);
    }

    public static LoginUser get() {
        return HOLDER.get();
    }

    public static Integer getUserId() {
        LoginUser user = HOLDER.get();
        return user == null ? null : user.getId();
    }

    public static LoginUser require() {
        LoginUser user = HOLDER.get();
        if (user == null) {
            throw new com.neusoft.elderlycare.common.BusinessException(401, "未登录或登录已过期");
        }
        return user;
    }

    public static void clear() {
        HOLDER.remove();
    }
}
