package com.hjc.lss.domain.enums;

/**
 * 数据质量位（SRS 5.2 报文说明：q=0 正常，q=1 越量程被清洗）。
 *
 * <p>质量位随遥测数据一起入库：越量程或跳变过大的数据不丢弃（保留现场证据），
 * 但标记为可疑，看板以灰点展示、不计入统计、不参与告警判定。</p>
 */
public enum QualityFlag {

    /** 0 正常 */
    NORMAL(0, "正常"),
    /** 1 可疑：越量程、跳变过大或无法通过合理性检查 */
    SUSPECT(1, "可疑");

    private final int code;
    private final String label;

    QualityFlag(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public int getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }
}
