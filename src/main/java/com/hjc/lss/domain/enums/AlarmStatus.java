package com.hjc.lss.domain.enums;

/**
 * 告警状态机（SRS 4.3（6）：待确认 → 处置中 → 已关闭，单向流转）。
 *
 * <p>状态只允许 {@link #canTransitTo(AlarmStatus)} 允许的方向变化，
 * 配合业务层的乐观锁，防止两个巡检员同时确认产生重复处置记录。</p>
 */
public enum AlarmStatus {

    /** 0 待确认：告警已生成、通知已发出，等待责任人响应 */
    PENDING(0, "待确认"),
    /** 1 处置中：责任人已确认，正在现场处理 */
    HANDLING(1, "处置中"),
    /** 2 已关闭：处置记录已归档，告警从待办移除 */
    CLOSED(2, "已关闭");

    private final int code;
    private final String label;

    AlarmStatus(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public int getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    /** 单向流转校验：已关闭是终态，不允许回退或重复关闭 */
    public boolean canTransitTo(AlarmStatus target) {
        return switch (this) {
            case PENDING -> target == HANDLING;
            case HANDLING -> target == CLOSED;
            case CLOSED -> false;
        };
    }

    public static AlarmStatus of(Integer code) {
        if (code != null) {
            for (AlarmStatus status : values()) {
                if (status.code == code) {
                    return status;
                }
            }
        }
        return PENDING;
    }
}
