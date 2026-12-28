package com.hjc.lss.controller;

import com.hjc.lss.common.api.PageResult;
import com.hjc.lss.common.api.Result;
import com.hjc.lss.domain.entity.AuditLog;
import com.hjc.lss.security.RequirePermission;
import com.hjc.lss.service.AuditService;
import java.time.LocalDateTime;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 操作审计查询接口（FR-M05-004）。
 *
 * <p>审计日志只读不写：写入由 {@code AuditService} 在各业务动作内部完成，
 * 这里只提供“按操作人 + 时间段”检索，满足 SRS 4.2（6）的追溯要求。
 * 生产环境建议再叠一层库级权限（应用账号只有 INSERT/SELECT，没有 UPDATE/DELETE），
 * 保证日志不可篡改。</p>
 */
@RestController
@RequestMapping("/api/audit")
public class AuditController {

    private final AuditService auditService;

    public AuditController(AuditService auditService) {
        this.auditService = auditService;
    }

    /** 审计日志分页 */
    @GetMapping("/page")
    @RequirePermission("audit:read")
    public Result<PageResult<AuditLog>> page(
            @RequestParam(defaultValue = "1") int pageNo,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String operator,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime from,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime to) {
        LocalDateTime end = to == null ? LocalDateTime.now() : to;
        LocalDateTime start = from == null ? end.minusDays(7) : from;
        return Result.ok(auditService.page(pageNo, pageSize, operator, start, end));
    }
}
