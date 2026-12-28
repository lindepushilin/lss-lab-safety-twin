package com.hjc.lss.domain.enums;

/**
 * 告警等级（BR-004）。
 *
 * <p>等级决定三件事：通知对象、通知渠道、大屏配色。配色固定不可随意更改（BR-011），
 * 因此把色值放在枚举里，前后端共用同一份定义，避免各处写错颜色。</p>
 */
public enum AlarmLevel {

    /** 一级：烟雾、可燃气体报警或温度 > 60 ℃，全渠道通知 */
    L1(1, "一级", "#C00000"),
    /** 二级：温度越上限持续 60 s、湿度越限持续 5 分钟 */
    L2(2, "二级", "#ED7D31"),
    /** 三级：轻微越限、恢复通知与设备离线 */
    L3(3, "三级", "#2E75B6");

    private final int code;
    private final String label;
    private final String color;

    AlarmLevel(int code, String label, String color) {
        this.code = code;
        this.label = label;
        this.color = color;
    }

    public int getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public String getColor() {
        return color;
    }

    /** 由数据库 tinyint 还原枚举；未知值按三级处理，保证不因脏数据抛异常 */
    public static AlarmLevel of(Integer code) {
        if (code == null) {
            return L3;
        }
        for (AlarmLevel level : values()) {
            if (level.code == code) {
                return level;
            }
        }
        return L3;
    }
}
