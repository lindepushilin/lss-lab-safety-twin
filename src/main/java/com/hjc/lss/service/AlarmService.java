package com.hjc.lss.service;

import com.hjc.lss.common.api.PageResult;
import com.hjc.lss.domain.dto.AlarmDraft;
import com.hjc.lss.domain.entity.Alarm;
import com.hjc.lss.domain.entity.Gateway;
import com.hjc.lss.domain.vo.AlarmVO;
import java.util.Map;

/**
 * 告警服务（模块 M03）。
 *
 * <p>职责边界：规则引擎只产出“草稿”，本服务负责落库前的所有业务动作——
 * 生成告警编号、去抖合并、写入通知队列、驱动状态机。</p>
 */
public interface AlarmService {

    /**
     * 生成告警（SRS 5.3 {@code AlarmService.raise}）。
     *
     * <p>去抖合并规则（BR-005）：同测点、同等级、5 分钟内再次命中，不新增记录，
     * 而是把原记录 {@code repeat_count + 1} 并刷新 {@code last_hit_time}，也不再重复推送。</p>
     *
     * @return 新增或合并后的告警
     */
    Alarm raise(AlarmDraft draft);

    /** 网关离线告警（BR-010）：三级、无测点，按“实验室 + 类型”去重 */
    Alarm raiseGatewayOffline(Gateway gateway);

    /** 告警分页查询（默认只查待确认，支持等级/状态/实验室筛选） */
    PageResult<AlarmVO> page(int pageNo, int pageSize, Long labId, Integer level, Integer status);

    /** 告警详情 */
    AlarmVO detail(Long alarmId);

    /**
     * 扫描超时未确认告警并升级为一级（BR-006），返回升级条数。
     *
     * @param timeoutMinutes 未确认超时分钟数
     */
    int escalateTimeout(int timeoutMinutes);

    /** 当前未关闭告警数（大屏顶部横幅） */
    long countOpen(Long labId);

    /** 未关闭告警按测点聚合的最高等级，供看板与孪生上色 */
    Map<Long, Integer> openLevelByMetric(Long labId);
}
