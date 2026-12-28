package com.hjc.lss.config;

import com.hjc.lss.security.AuthInterceptor;
import java.nio.file.Paths;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web 层配置：登录拦截、跨域、静态资源映射。
 *
 * <p>放行清单的口径是“不需要登录也能访问”的最小集合：
 * 登录与验证码接口、网关自注册接口（走 HMAC 签名而非 JWT）、
 * WebSocket 握手、演示页面与 H2 控制台（仅演示 profile 开放）。</p>
 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final AuthInterceptor authInterceptor;
    private final LssProperties props;

    public WebMvcConfig(AuthInterceptor authInterceptor, LssProperties props) {
        this.authInterceptor = authInterceptor;
        this.props = props;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/api/**")
                .excludePathPatterns(
                        "/api/auth/login",
                        "/api/auth/captcha",
                        "/api/auth/refresh",
                        "/api/gateway/register",     // 网关接入用 HMAC 签名鉴权（BR-002）
                        "/api/demo/**",              // 演示用网关模拟器
                        "/api/ping"
                );
    }

    /** 开发期允许跨域，便于前后端分离调试；生产由 Nginx 同源部署，无需跨域 */
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**")
                .allowedOriginPatterns("*")
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .exposedHeaders("X-Trace-Id")
                .maxAge(3600);
    }

    /** 平面图与现场照片以静态资源方式对外提供，路径与数据库中的 plan_url 对应 */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String root = Paths.get(props.getStorage().root()).toAbsolutePath().toUri().toString();
        registry.addResourceHandler("/uploads/**").addResourceLocations(root);
    }
}
