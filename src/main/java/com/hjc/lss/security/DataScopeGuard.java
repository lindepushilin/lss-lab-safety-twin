package com.hjc.lss.security;

import com.hjc.lss.common.api.ErrorCode;
import com.hjc.lss.common.exception.BizException;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 实验室数据权限校验（SRS 2.2：RBAC + 数据范围双重控制）。
 *
 * <p>RBAC 决定“能不能进这个功能”，数据权限决定“能看哪几间实验室”。
 * 典型场景：巡检员拥有 alarm:read 权限，但只授权了 LAB-A301，
 * 访问 A302 的告警必须返回 403（验收项 FR-M05-003）。</p>
 *
 * <p>约定：所有“按实验室取数”的 service 方法，第一步都调用 {@link #assertLab(Long)}；
 * 列表查询用 {@link #visibleLabs()} 生成 SQL 过滤条件。</p>
 */
@Component
public class DataScopeGuard {

    /** 校验当前用户是否可访问该实验室 */
    public void assertLab(Long labId) {
        LoginUser user = UserContext.require();
        if (!user.canSeeLab(labId)) {
            throw new BizException(ErrorCode.NO_PERMISSION);
        }
    }

    /**
     * 当前用户可见的实验室列表。
     *
     * @return 管理员返回 null（表示不加过滤），其余返回白名单
     */
    public List<Long> visibleLabs() {
        LoginUser user = UserContext.require();
        return user.roleLevel() == 1 ? null : user.labIds();
    }
}
