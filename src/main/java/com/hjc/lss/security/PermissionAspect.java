package com.hjc.lss.security;

import com.hjc.lss.common.api.ErrorCode;
import com.hjc.lss.common.exception.BizException;
import com.hjc.lss.service.AuditService;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.stereotype.Component;

/**
 * RBAC 权限切面。
 *
 * <p>校验顺序：先确认已登录（{@link UserContext} 有值），再确认权限码命中。
 * 管理员角色的权限集合为 {@code *}，因此无需为每个新接口单独授权。
 * 越权访问返回 1105（HTTP 403）并写审计，满足 SRS 4.2（4）“越权访问记录审计日志”。</p>
 */
@Aspect
@Component
public class PermissionAspect {

    private final AuditService auditService;

    public PermissionAspect(AuditService auditService) {
        this.auditService = auditService;
    }

    @Before("@annotation(requirePermission)")
    public void check(JoinPoint joinPoint, RequirePermission requirePermission) {
        LoginUser user = UserContext.require();
        if (user.hasPermission(requirePermission.value())) {
            return;
        }
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        String target = signature.getDeclaringType().getSimpleName() + "." + signature.getName();
        auditService.recordAsync(user, "PERMISSION_DENIED", target, "FAIL",
                "缺少权限 " + requirePermission.value());
        throw new BizException(ErrorCode.NO_PERMISSION);
    }
}
