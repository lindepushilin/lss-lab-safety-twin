package com.hjc.lss.domain.vo;

/**
 * 遥测入库结果（SRS 5.3 {@code ingest} 出参）。
 *
 * @param accepted   成功写入的测点数
 * @param rejected   被拒绝的点数（格式错误、时间戳过期、测点未登记）
 * @param duplicated 幂等去重丢弃的点数（网关重发）
 * @param reason     首个拒绝原因，便于网关侧定位问题
 */
public record IngestResult(int accepted, int rejected, int duplicated, String reason) {

    public static IngestResult empty() {
        return new IngestResult(0, 0, 0, null);
    }

    public IngestResult plus(IngestResult other) {
        return new IngestResult(accepted + other.accepted, rejected + other.rejected,
                duplicated + other.duplicated, reason != null ? reason : other.reason);
    }
}
