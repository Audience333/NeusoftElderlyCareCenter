package com.neusoft.elderlycare.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 动作级权限码：标在 Controller 方法上，由 AuthInterceptor 统一校验。
 * 权限码与角色的对应关系存放在 permission / role_permission 表。
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequirePerm {
    String value();
}
