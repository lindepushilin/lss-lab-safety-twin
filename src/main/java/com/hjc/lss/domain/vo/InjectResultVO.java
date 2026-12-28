package com.hjc.lss.domain.vo;

import java.util.List;

/**
 * 一次测点级注入的结果回执。
 *
 * <p>比 {@link IngestResult} 多出来的都是「给操作者看的事实」：
 * 这次注入到底新产生了几个告警、是哪些（前端可以高亮）、
 * 以及哪几个测点进入了保持状态。只回「受理 5 条」的话，
 * 演示者还得自己切到告警中心数一遍，容易数错也说不出个准数。</p>
 *
 * @param ingest       底层接入链路的结果（受理 / 拒绝 / 去重）
 * @param newAlarms    本次注入新产生的未关闭告警数
 * @param openBefore   注入前该实验室未关闭告警数
 * @param openAfter    注入后该实验室未关闭告警数
 * @param newAlarmIds  本次新增的告警 ID（按触发时间升序），前端用于高亮
 * @param heldMetricIds 进入保持状态的测点 ID
 * @param holdSeconds  保持秒数（0 表示只影响本次采样）
 * @param note         人话说明，例如「2 个测点越限，其中 1 条命中一级规则」
 */
public record InjectResultVO(
        IngestResult ingest,
        int newAlarms,
        int openBefore,
        int openAfter,
        List<Long> newAlarmIds,
        List<Long> heldMetricIds,
        int holdSeconds,
        String note) {
}
