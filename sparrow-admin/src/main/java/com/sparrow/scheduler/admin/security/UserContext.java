package com.sparrow.scheduler.admin.security;

/**
 * 用户上下文
 * <p>
 * 使用 ThreadLocal 存储当前请求的用户信息，
 * 在拦截器中设置，在业务代码中获取。
 */
public class UserContext {

    private static final ThreadLocal<LoginUser> CONTEXT = new ThreadLocal<>();

    private UserContext() {
    }

    /**
     * 设置当前登录用户
     */
    public static void set(LoginUser user) {
        CONTEXT.set(user);
    }

    /**
     * 获取当前登录用户
     */
    public static LoginUser get() {
        return CONTEXT.get();
    }

    /**
     * 获取当前登录用户ID
     */
    public static Long getUserId() {
        LoginUser user = get();
        return user != null ? user.getUserId() : null;
    }

    /**
     * 获取当前登录用户名
     */
    public static String getUsername() {
        LoginUser user = get();
        return user != null ? user.getUsername() : null;
    }

    /**
     * 获取当前登录用户角色
     */
    public static String getRole() {
        LoginUser user = get();
        return user != null ? user.getRole() : null;
    }

    /**
     * 清除上下文（防止内存泄漏）
     */
    public static void clear() {
        CONTEXT.remove();
    }

    /**
     * 登录用户信息
     */
    public static class LoginUser {
        private final Long userId;
        private final String username;
        private final String role;

        public LoginUser(Long userId, String username, String role) {
            this.userId = userId;
            this.username = username;
            this.role = role;
        }

        public Long getUserId() {
            return userId;
        }

        public String getUsername() {
            return username;
        }

        public String getRole() {
            return role;
        }
    }
}
