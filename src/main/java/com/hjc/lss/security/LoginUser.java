package com.hjc.lss.security;

import java.util.List;
import java.util.Set;

/**
 * 当前登录用户（请求级只读快照）。
 *
 * <p>数据来源：JWT 载荷。为避免每个请求都查库，角色、权限码与可见实验室在登录时写入令牌，
 * 令牌有效期 2 小时，权限调整最迟 2 小时后生效；管理员也可通过吊销接口强制失效。</p>
 *
 * @param userId   用户 ID
 * @param username 登录账号
 * @param realName 真实姓名（审计日志快照用）
 * @param roleCode 角色编码，如 ROLE-01
 * @param roleName 角色名称
 * @param roleLevel 权限级别：1 高 / 2 中 / 3 低
 * @param perms    权限码集合，含 * 表示全部权限
 * @param labIds   可见实验室 ID 列表；roleLevel=1 时忽略此限制
 */
public record LoginUser(Long userId, String username, String realName, String roleCode, String roleName,
                        int roleLevel, Set<String> perms, List<Long> labIds) {

    /** 是否拥有指定权限码；管理员（*）直接放行 */
    public boolean hasPermission(String permission) {
        return perms.contains("*") || perms.contains(permission);
    }

    /** 是否可访问指定实验室：管理员放行，其余按数据权限白名单 */
    public boolean canSeeLab(Long labId) {
        return roleLevel == 1 || (labId != null && labIds.contains(labId));
    }
}
