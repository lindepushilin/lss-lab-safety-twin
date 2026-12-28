package com.hjc.lss.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 链路编号过滤器。
 *
 * <p>作用：为每个请求生成 {@code traceId} 并写入日志 MDC，使“一次请求”在网关接入、
 * 遥测入库、规则判定、告警通知各环节的日志可以用同一个编号串起来（SRS 4.4（5））。
 * 若调用方（Nginx 或前端）已带 {@code X-Trace-Id}，则沿用，便于端到端排查。</p>
 *
 * <p>实现要点：</p>
 * <ul>
 *   <li>继承 {@link OncePerRequestFilter}，保证异步转发时不重复生成；</li>
 *   <li>请求结束必须 {@code MDC.clear()}，否则线程池复用会把脏 traceId 带到下一个请求。</li>
 * </ul>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TraceIdFilter extends OncePerRequestFilter {

    /** 日志 MDC 与响应头共用的键名 */
    public static final String TRACE_ID = "traceId";
    /** 允许调用方透传的请求头 */
    public static final String HEADER = "X-Trace-Id";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String traceId = request.getHeader(HEADER);
        if (traceId == null || traceId.isBlank()) {
            // 取 UUID 前 16 位即可，足够区分且日志更短
            traceId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        }
        MDC.put(TRACE_ID, traceId);
        response.setHeader(HEADER, traceId);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(TRACE_ID);
        }
    }
}
