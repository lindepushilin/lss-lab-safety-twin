package com.hjc.lss.controller;

import com.hjc.lss.common.api.Result;
import com.hjc.lss.domain.dto.LoginCmd;
import com.hjc.lss.domain.vo.TokenVO;
import com.hjc.lss.security.CaptchaService;
import com.hjc.lss.security.LoginUser;
import com.hjc.lss.security.UserContext;
import com.hjc.lss.service.AuditService;
import com.hjc.lss.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证接口（SRS 5.1 表 5-1 中的 /api/auth/*）。
 *
 * <p>本控制器是唯一允许匿名访问的业务入口（见 {@code WebMvcConfig} 放行清单）：
 * 验证码、登录、刷新令牌。其余接口都要带 {@code Authorization: Bearer <token>}，
 * 由 {@code AuthInterceptor} 统一校验，控制器里不再写鉴权代码。</p>
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final AuditService auditService;

    public AuthController(AuthService authService, AuditService auditService) {
        this.authService = authService;
        this.auditService = auditService;
    }

    /** 取图形验证码：返回 captchaId 与 base64 图片，5 分钟有效且一次性使用 */
    @GetMapping("/captcha")
    public Result<CaptchaService.Captcha> captcha() {
        return Result.ok(authService.captcha());
    }

    /** 账号密码登录（SRS 4.2（3）：验证码 + 5 次失败锁 10 分钟） */
    @PostMapping("/login")
    public Result<TokenVO> login(@RequestBody @Valid LoginCmd cmd) {
        return Result.ok(authService.login(cmd));
    }

    /** 刷新访问令牌：刷新令牌 7 天有效，过期后必须重新登录 */
    @PostMapping("/refresh")
    public Result<TokenVO> refresh(@RequestParam String refreshToken) {
        return Result.ok(authService.refresh(refreshToken));
    }

    /** 当前登录人信息（含权限码与可见实验室），前端据此渲染菜单与数据范围 */
    @GetMapping("/me")
    public Result<LoginUser> me() {
        return Result.ok(UserContext.require());
    }

    /** 退出登录：令牌是无状态的，服务端只做审计留痕，前端负责丢弃本地令牌 */
    @PostMapping("/logout")
    public Result<Void> logout() {
        LoginUser user = UserContext.get();
        if (user != null) {
            auditService.recordAsync(user, "LOGOUT", "user:" + user.userId(), "SUCCESS", "退出登录");
        }
        return Result.ok();
    }
}
