package com.hjc.lss.domain.dto;

import java.util.List;

/**
 * 遥测批量报文（SRS 表 5-2，主题 {@code /lss/gw/{gwSn}/up/telemetry}）。
 *
 * <p>报文示例：
 * <pre>
 * { "gwSn":"GW-A301-01", "ts":1765670400, "seq":10231,
 *   "data":[ {"dev":"TH-01","metric":"temp","v":26.4,"q":0} ] }
 * </pre>
 * 单条报文最多承载 200 个测点、不超过 4 KB；{@code seq} 为网关报文序号，
 * 与 {@code gwSn} 一起构成幂等键，用于断网补传去重（FR-M02-004）。</p>
 *
 * @param gwSn 网关序列号
 * @param ts   报文打包时间（秒）
 * @param seq  报文序号，网关重启后继续递增
 * @param data 测点数据数组
 */
public record TelemetryBatch(String gwSn, long ts, long seq, List<MetricSample> data) {

    /**
     * 单个测点采样值。
     *
     * @param dev    设备编号，网关内唯一（如 TH-01）
     * @param metric 物理量（如 temp / humi / smoke / gas / door）
     * @param v      采样值
     * @param q      数据质量位：0 正常，1 网关侧已判定越量程
     */
    public record MetricSample(String dev, String metric, double v, int q) {
    }
}
