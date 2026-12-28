package com.hjc.lss.service;

import com.hjc.lss.common.api.PageResult;
import com.hjc.lss.domain.entity.AuditLog;
import com.hjc.lss.security.LoginUser;
import java.time.LocalDateTime;

/**
 * 操作审计服务（FR-M05-004，SRS 4.2（6））。
 *
 * <p>留痕范围：登录、配置变更、告警处置、数据导出；日志只追加不修改，保留 180 天，
 * 支持按操作人与时间段检索。</p>
 */
public interface AuditService {

    /** 同步落库：用于告警处置等“必须留痕”的动作，失败由实现类降级写本地文件 */
    void record(LoginUser user, String action, String target, String result, String detail);

    /** 异步落库：用于登录、越权等高频或非关键路径动作，避免拖慢主流程 */
    void recordAsync(LoginUser user, String action, String target, String result, String detail);

    /** 审计日志分页查询 */
    PageResult<AuditLog> page(int pageNo, int pageSize, String operator, LocalDateTime from, LocalDateTime to);
}
