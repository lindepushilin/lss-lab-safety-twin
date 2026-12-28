package com.hjc.lss.domain.vo;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 用户管理列表行（FR-M05-003）。
 *
 * <p>手机号在本 VO 组装阶段即完成脱敏（138****8888），
 * 明文手机号不出 service 层，避免出现在浏览器网络面板或日志中。</p>
 */
public record UserVO(Long id, String username, String realName, String phoneMasked,
                     Long roleId, String roleCode, String roleName, Integer status,
                     List<Long> labIds, LocalDateTime lastLogin) {
}
