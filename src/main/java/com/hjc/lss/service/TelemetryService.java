package com.hjc.lss.service;

import com.hjc.lss.domain.dto.TelemetryBatch;
import com.hjc.lss.domain.vo.IngestResult;

/**
 * 遥测接入服务（模块 M02）。
 *
 * <p>调用链：MQTT 监听器 → {@link #ingest} → 校验清洗 → 限频合并 → 时序入库
 * → 更新最新值/设备影子 → 规则判定 → 告警 → 推送大屏。</p>
 */
public interface TelemetryService {

    /**
     * 受理一批遥测报文（SRS 5.3 {@code TelemetryService.ingest}）。
     *
     * @param batch 网关批次报文（≤ 200 个测点）
     * @return 受理结果统计，网关可据此判断是否需要重发
     */
    IngestResult ingest(TelemetryBatch batch);

    /**
     * 从原始 JSON 受理（MQTT 载荷入口）。
     *
     * @param payload 原始报文，超过 4 KB 直接拒绝
     * @return 受理结果
     */
    IngestResult ingestRaw(String payload);
}
