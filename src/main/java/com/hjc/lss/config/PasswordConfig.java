package com.hjc.lss.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 口令加密配置。
 *
 * <p>SRS 4.2（3）要求 bcrypt、cost = 10：cost 每加 1 计算量翻倍，10 次方在普通服务器上
 * 约 50—80 ms，既能抵抗离线暴力破解，又不至于让登录接口变慢。</p>
 *
 * <p>这里只引入 spring-security-crypto 的加密工具，不引入整套 Spring Security 过滤链：
 * 本项目的鉴权链路是“拦截器 + JWT + 注解切面”，比过滤器链更轻、更容易讲清楚。</p>
 */
@Configuration
public class PasswordConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(10);
    }
}
