package com.hjc.lss.security;

import com.hjc.lss.common.api.ErrorCode;
import com.hjc.lss.common.exception.BizException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 登录拦截器：解析 Bearer 令牌并写入 {@link UserContext}。
 *
 * <p>放行清单在 {@code WebMvcConfig} 中配置（登录、验证码、演示接口、WebSocket 握手、H2 控制台）。
 * 令牌缺失或非法时抛 401 业务异常，由全局异常处理器统一输出
 * {@code {code:"1104"}}，前端据此跳转登录页。</p>
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    private static final String HEADER = "Authorization";
    private static final String PREFIX = "Bearer ";

    private final JwtService jwtService;

    public AuthInterceptor(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // 预检请求直接放行，避免 CORS 场景下 401 阻断
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String header = request.getHeader(HEADER);
        if (header == null || !header.startsWith(PREFIX)) {
            throw new BizException(ErrorCode.TOKEN_INVALID);
        }
        UserContext.set(jwtService.parseAccessToken(header.substring(PREFIX.length()).trim()));
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        // 必须清理，Tomcat 线程复用会把上一个用户的身份带到下一个请求
        UserContext.clear();
    }
}
