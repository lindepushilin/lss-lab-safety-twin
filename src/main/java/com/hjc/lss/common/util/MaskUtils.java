package com.hjc.lss.common.util;

/**
 * 脱敏工具。
 *
 * <p>SRS 4.2（5）：页面展示手机号时脱敏为 {@code 138****8888}。
 * 脱敏发生在 VO 组装阶段而不是前端，避免敏感数据出现在浏览器网络面板里。</p>
 */
public final class MaskUtils {

    private MaskUtils() {
    }

    /** 手机号脱敏：保留前 3 位与后 4 位 */
    public static String phone(String phone) {
        if (phone == null || phone.length() < 7) {
            return phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }

    /** 网关序列号脱敏：SCADA 大屏演示时使用，仅保留后 4 位 */
    public static String tail(String value, int keep) {
        if (value == null || value.length() <= keep) {
            return value;
        }
        return "****" + value.substring(value.length() - keep);
    }
}
