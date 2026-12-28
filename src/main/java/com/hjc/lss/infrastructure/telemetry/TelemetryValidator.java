package com.hjc.lss.infrastructure.telemetry;

import com.hjc.lss.config.LssProperties;
import com.hjc.lss.domain.entity.Metric;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import org.springframework.stereotype.Component;

/**
 * 遥测数据校验与清洗（FR-M02-002、BR-003）。
 *
 * <p>三条判定，顺序不能反——先判时间，再判量程，最后判跳变，否则会把“补传的历史数据”
 * 误判为跳变异常。</p>
 *
 * <ol>
 *   <li><b>时间戳</b>：与平台时间偏差超过 5 分钟直接<b>拒绝入库</b>，计入“过期报文”。
 *       依据 BR-003；与 UC-M02-001 异常流 3b 的表述差异已在设计说明中记录为“以业务规则为准”；</li>
 *   <li><b>量程</b>：超出 {@code range_min ~ range_max} 的数据<b>标记 q=1 后入库</b>，
 *       页面上灰点展示、不计入统计、不参与告警（验收项 FR-M02-002 的判定标准）；</li>
 *   <li><b>跳变</b>：与上一条正常值相比，变化幅度超过量程的 30% 视为可疑，
 *       同样标记 q=1，用于抑制传感器接触不良导致的尖刺。</li>
 * </ol>
 */
@Component
public class TelemetryValidator {

    private final LssProperties props;

    public TelemetryValidator(LssProperties props) {
        this.props = props;
    }

    /**
     * 校验一条采样值。
     *
     * @param metric    测点定义（提供量程）
     * @param value     采样值
     * @param gatewayQ  网关侧质量位（0 正常，1 网关已判越量程）
     * @param sampleTs  采集时间
     * @param now       平台当前时间
     * @param lastValue 该测点上一正常值，无历史时传 null
     * @return 校验结果
     */
    public ValidationResult check(Metric metric, double value, int gatewayQ,
                                  LocalDateTime sampleTs, LocalDateTime now, BigDecimal lastValue) {
        long deviation = Math.abs(Duration.between(sampleTs, now).getSeconds());
        if (deviation > props.getTelemetry().timestampToleranceSeconds()) {
            return ValidationResult.rejected("时间戳偏差 " + deviation + " 秒，超过 5 分钟容差，计入过期报文");
        }

        int quality = gatewayQ == 1 ? 1 : 0;
        String reason = quality == 1 ? "网关侧判定越量程" : null;

        // 量程校验：任一越界即标记可疑
        if (quality == 0 && metric.getRangeMin() != null && metric.getRangeMax() != null) {
            double min = metric.getRangeMin().doubleValue();
            double max = metric.getRangeMax().doubleValue();
            if (value < min || value > max) {
                quality = 1;
                reason = String.format("数值 %.2f 超出量程 [%.2f, %.2f]", value, min, max);
            }
        }

        // 跳变校验：仅对正常值做，且需要历史值
        if (quality == 0 && lastValue != null && metric.getRangeMin() != null && metric.getRangeMax() != null) {
            double span = metric.getRangeMax().doubleValue() - metric.getRangeMin().doubleValue();
            if (span > 0) {
                double jump = Math.abs(value - lastValue.doubleValue()) / span;
                if (jump > props.getTelemetry().maxJumpRatio()) {
                    quality = 1;
                    reason = String.format("相邻采样跳变量 %.0f%% 超过阈值 %.0f%%", jump * 100,
                            props.getTelemetry().maxJumpRatio() * 100);
                }
            }
        }
        return ValidationResult.accepted(quality, reason);
    }

    /**
     * 校验结果。
     *
     * @param accepted 是否入库（false 表示过期报文，直接丢弃并计数）
     * @param quality  质量位：0 正常 / 1 可疑
     * @param reason   被清洗或拒绝的原因，写入日志与链路统计，便于追溯
     */
    public record ValidationResult(boolean accepted, int quality, String reason) {

        public static ValidationResult accepted(int quality, String reason) {
            return new ValidationResult(true, quality, reason);
        }

        public static ValidationResult rejected(String reason) {
            return new ValidationResult(false, 1, reason);
        }

        public boolean suspect() {
            return quality == 1;
        }
    }
}
