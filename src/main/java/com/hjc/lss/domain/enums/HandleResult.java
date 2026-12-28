package com.hjc.lss.domain.enums;

/**
 * 处置结果（SRS 表 6-8）。
 *
 * <p>选择“需维修”时，平台会自动生成站内维修提醒并通知管理员（UC-M03-006 步骤 6）。</p>
 */
public enum HandleResult {

    /** 1 误报：判定为传感器抖动或人为误触 */
    FALSE_ALARM(1, "误报"),
    /** 2 已处理：现场已排除隐患 */
    HANDLED(2, "已处理"),
    /** 3 需维修：设备或线路故障，需转维修流程 */
    NEED_REPAIR(3, "需维修");

    private final int code;
    private final String label;

    HandleResult(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public int getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public static HandleResult of(Integer code) {
        if (code != null) {
            for (HandleResult result : values()) {
                if (result.code == code) {
                    return result;
                }
            }
        }
        throw new IllegalArgumentException("未知的处置结果：" + code);
    }
}
