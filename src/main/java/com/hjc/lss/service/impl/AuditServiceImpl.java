package com.hjc.lss.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.hjc.lss.common.api.PageResult;
import com.hjc.lss.domain.entity.AuditLog;
import com.hjc.lss.mapper.AuditLogMapper;
import com.hjc.lss.security.LoginUser;
import com.hjc.lss.service.AuditService;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 审计服务实现（SRS 5.3 {@code AuditServiceImpl.record}）。
 *
 * <p>关键实现点：
 * <ul>
 *   <li>异步落库，但<b>失败不能静默</b>：写库失败时降级写日志文件，保证审计不丢；</li>
 *   <li>操作人姓名做快照（{@code operator_name}），用户改名或删除后历史记录仍可读；</li>
 *   <li>IP 从请求上下文取，异步线程里取不到就留空——不为了一个 IP 把用户信息一路透传。</li>
 * </ul></p>
 */
@Service
public class AuditServiceImpl implements AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditServiceImpl.class);
    /** 审计日志文件降级路径，与 logback 的滚动策略无关，独立保存 */
    private static final Logger fallback = LoggerFactory.getLogger("AUDIT_FALLBACK");

    private final AuditLogMapper auditLogMapper;

    public AuditServiceImpl(AuditLogMapper auditLogMapper) {
        this.auditLogMapper = auditLogMapper;
    }

    @Override
    public void record(LoginUser user, String action, String target, String result, String detail) {
        AuditLog entity = new AuditLog();
        entity.setOperatorId(user == null ? null : user.userId());
        entity.setOperatorName(user == null ? "anonymous" : user.realName());
        entity.setAction(action);
        entity.setTarget(target);
        entity.setResult(result);
        entity.setDetail(detail);
        entity.setIp(currentIp());
        entity.setCreatedAt(LocalDateTime.now());
        try {
            auditLogMapper.insert(entity);
        } catch (Exception e) {
            // 数据库不可用时降级：审计信息写入独立日志文件，事后可由运维补录
            log.error("审计落库失败，已降级写入文件：action={} target={}", action, target, e);
            fallback.info("{}|{}|{}|{}|{}|{}|{}", entity.getCreatedAt(), entity.getOperatorName(),
                    action, target, result, detail, entity.getIp());
        }
    }

    @Override
    @Async("auditExecutor")
    public void recordAsync(LoginUser user, String action, String target, String result, String detail) {
        record(user, action, target, result, detail);
    }

    @Override
    public PageResult<AuditLog> page(int pageNo, int pageSize, String operator,
                                     LocalDateTime from, LocalDateTime to) {
        LambdaQueryWrapper<AuditLog> wrapper = new LambdaQueryWrapper<AuditLog>()
                .like(operator != null && !operator.isBlank(), AuditLog::getOperatorName, operator)
                .ge(from != null, AuditLog::getCreatedAt, from)
                .le(to != null, AuditLog::getCreatedAt, to)
                .orderByDesc(AuditLog::getCreatedAt);
        return PageResult.of(auditLogMapper.selectPage(new Page<>(pageNo, pageSize), wrapper));
    }

    /** 从当前请求取真实 IP（Nginx 转发时取 X-Forwarded-For 第一段） */
    private String currentIp() {
        ServletRequestAttributes attributes =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            return null;
        }
        HttpServletRequest request = attributes.getRequest();
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
