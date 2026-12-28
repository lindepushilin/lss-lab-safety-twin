package com.hjc.lss.domain.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 登录请求。
 *
 * @param username    登录账号
 * @param password    明文口令（HTTPS 传输，服务端 bcrypt 比对，不落库）
 * @param captchaId   验证码编号，由 /api/auth/captcha 下发
 * @param captchaCode 用户输入的验证码
 */
public record LoginCmd(
        @NotBlank(message = "请输入账号") String username,
        @NotBlank(message = "请输入密码") String password,
        @NotBlank(message = "请输入验证码") String captchaId,
        @NotBlank(message = "请输入验证码") String captchaCode) {
}
