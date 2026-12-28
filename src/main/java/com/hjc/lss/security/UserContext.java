package com.hjc.lss.security;

import com.hjc.lss.common.api.ErrorCode;
import com.hjc.lss.common.exception.BizException;

/**
 * 登录用户上下文（ThreadLocal）。
 *
 * <p>由 {@link AuthInterceptor} 在请求进入时写入、请求结束时清理；
 * service 层通过 {@link #require()} 取当前操作人，避免把用户信息一路作为参数传递。
 * 使用 ThreadLocal 的前提是“同一请求同一线程”——本项目未使用异步 Servlet，
 * 异步任务（通知、审计）需显式传参，读取上下文会得到 null。</p>
 */
public final class UserContext {

    private static final ThreadLocal<LoginUser> HOLDER = new ThreadLocal<>();

    private UserContext() {
    }

    public static void set(LoginUser user) {
        HOLDER.set(user);
    }

    public static LoginUser get() {
        return HOLDER.get();
    }

    /** 取当前用户，未登录直接抛 401，供 service 层做审计与权限判断 */
    public static LoginUser require() {
        LoginUser user = HOLDER.get();
        if (user == null) {
            throw new BizException(ErrorCode.TOKEN_INVALID);
        }
        return user;
    }

    /** 请求结束必须调用，防止线程池复用导致用户串号 */
    public static void clear() {
        HOLDER.remove();
    }
}
