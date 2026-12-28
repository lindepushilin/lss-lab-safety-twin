package com.hjc.lss.domain.enums;

/**
 * 设备类型（SRS 表 6-4）。
 *
 * <p>设备类型决定“默认测点”：温湿度一体传感器含温度、湿度两个测点，
 * 其余设备一个测点。新增一类传感器时，只需在此枚举与解析器中扩展，不改动核心流程
 * （SRS 4.4（5）可维护性要求）。</p>
 */
public enum DevType {

    /** 温湿度一体（SHT30）：默认测点 temp + humi */
    TH("温湿度", new String[]{"temp", "humi"}, new String[]{"温度", "湿度"}),
    /** 烟雾（MQ-2）：默认测点 smoke */
    SMOKE("烟雾", new String[]{"smoke"}, new String[]{"烟雾浓度"}),
    /** 可燃气体（MQ-9）：默认测点 gas */
    GAS("可燃气体", new String[]{"gas"}, new String[]{"可燃气体"}),
    /** 门磁开关：默认测点 door */
    DOOR("门磁", new String[]{"door"}, new String[]{"门磁状态"}),

    /*
     * ===== 以下五类按实验室工艺补充的专业测点（GBZ / GB 50019 / GB 50493 口径）=====
     *
     * 为什么单独成类型而不是塞进 GAS/TH：
     *   1) 物理量不同。氯气是 ppm 级有毒气体、VOC 是 ppm 级有机蒸气，两者报警阈值
     *      差两个数量级，若共用 gas 后缀，同一条规则无法同时适配，labVars 里同名变量
     *      还会互相覆盖（TelemetryServiceImpl 按后缀写变量表）。
     *   2) 安装高度不同。有毒气体按 GB/T 50493-2019 分"比空气重→距地 0.3—0.6 m"与
     *      "比空气轻→距顶 0.3—0.6 m"；漏液贴地；粉尘在呼吸带；风速在风管内。
     *      高度差异直接体现在数字孪生里，混用会让模型挂到错误标高。
     *   3) 一个类型只对应一个后缀，规则表达式里的变量名（toxic/leak/dust/wind/oven）
     *      与测点编码末段严格一致，这是 AlarmEngine.suffixOf() 的取值依据。
     */

    /** 有毒气体（电化学式，如氯气 4-Cl2 / VOC 光离子 PID）：默认测点 toxic，单位 ppm */
    TOXIC("有毒气体", new String[]{"toxic"}, new String[]{"有毒气体浓度"}),
    /** 漏液检测（定位式漏水绳 TLC-2200）：默认测点 leak，无量纲 0/1 */
    LEAK("漏液检测", new String[]{"leak"}, new String[]{"漏液状态"}),
    /** 粉尘浓度（激光散射 SDS011）：默认测点 dust，单位 μg/m³ */
    DUST("粉尘", new String[]{"dust"}, new String[]{"粉尘浓度"}),
    /** 排风风速（热线式 YW-300）：默认测点 wind，单位 m/s，属于"低于下限报警"的负向指标 */
    WIND("排风风速", new String[]{"wind"}, new String[]{"排风风速"}),
    /** 炉膛温度（K 型铠装热电偶）：默认测点 oven，单位 ℃，与室温 temp 分开以免变量覆盖 */
    OVEN("炉膛温度", new String[]{"oven"}, new String[]{"炉膛温度"});

    private final String label;
    /** 默认物理量后缀，与测点编码 “设备号-后缀” 对应 */
    private final String[] metricSuffixes;
    private final String[] metricNames;

    DevType(String label, String[] metricSuffixes, String[] metricNames) {
        this.label = label;
        this.metricSuffixes = metricSuffixes;
        this.metricNames = metricNames;
    }

    public String getLabel() {
        return label;
    }

    public String[] getMetricSuffixes() {
        return metricSuffixes;
    }

    public String[] getMetricNames() {
        return metricNames;
    }

    public static DevType of(String code) {
        if (code != null) {
            for (DevType type : values()) {
                if (type.name().equalsIgnoreCase(code)) {
                    return type;
                }
            }
        }
        throw new IllegalArgumentException("未知的设备类型：" + code);
    }
}
