package com.hjc.lss.service;

import com.hjc.lss.domain.dto.LoginCmd;
import com.hjc.lss.domain.vo.TokenVO;
import com.hjc.lss.security.CaptchaService;

/**
 * 认证服务（SRS 4.2（3））。
 *
 * <p>登录流程：图形验证码 → 账号锁定检查 → bcrypt 校验 → 签发 2 h 访问令牌与 7 d 刷新令牌
 * → 记录登录审计与最近登录时间。</p>
 */
public interface AuthService {

    /** 生成图形验证码 */
    CaptchaService.Captcha captcha();

    /** 账号密码登录 */
    TokenVO login(LoginCmd cmd);

    /** 用刷新令牌换新的访问令牌 */
    TokenVO refresh(String refreshToken);
}
