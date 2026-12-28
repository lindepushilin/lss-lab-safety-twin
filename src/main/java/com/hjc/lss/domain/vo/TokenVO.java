package com.hjc.lss.domain.vo;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 登录返回体。
 *
 * <p>访问令牌 2 小时、刷新令牌 7 天（SRS 4.2（3））；同时返回角色与可见实验室，
 * 前端据此渲染菜单与实验室选择器，避免首屏再发一次请求。</p>
 */
public record TokenVO(
        String accessToken,
        String refreshToken,
        LocalDateTime accessExpireAt,
        String realName,
        String roleCode,
        String roleName,
        Integer roleLevel,
        List<Long> labIds) {
}
