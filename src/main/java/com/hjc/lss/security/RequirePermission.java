package com.hjc.lss.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 权限声明注解（SRS 4.2（4）：在服务层以注解声明所需权限）。
 *
 * <p>用法：{@code @RequirePermission("alarm:handle")} 加在 controller 方法或 service 方法上，
 * 由 {@link PermissionAspect} 在调用前校验；校验失败返回 403 并记录越权审计。</p>
 *
 * <p>权限码采用“模块:动作”两段式：device:read / device:write / rule:write /
 * alarm:read / alarm:handle / twin:read / twin:write / user:manage / stat:read /
 * audit:read / report:export / gateway:register。</p>
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequirePermission {

    /** 需要的权限码 */
    String value();
}
