package com.hjc.lss.common.api;

/**
 * 错误码字典（SRS 2.4（4）：4 位数字，前两位标识模块，后两位为具体错误）。
 *
 * <p>编码约定：
 * <pre>
 *   10xx  通用与认证    11xx  权限与登录
 *   21xx  设备与测点    22xx  采集与存储
 *   23xx  告警与处置    24xx  数字孪生
 *   25xx  用户/报表/文件等系统管理
 *   5000  未预期的系统内部错误
 * </pre>
 *
 * <p>新增错误码只能追加，不得复用已废弃编号（与功能编号 FR-xxx 的管理方式一致）。</p>
 */
public enum ErrorCode {

    // ---------------- 通用 ----------------
    SUCCESS("1000", "操作成功"),
    BAD_REQUEST("1001", "请求参数不合法"),
    NOT_FOUND("1002", "请求的资源不存在"),
    INTERNAL_ERROR("5000", "系统繁忙，请稍后重试"),

    // ---------------- 认证与权限 ----------------
    LOGIN_FAILED("1101", "账号或密码错误"),
    CAPTCHA_ERROR("1102", "验证码错误或已过期"),
    ACCOUNT_LOCKED("1103", "账号已锁定，请稍后再试"),
    TOKEN_INVALID("1104", "登录状态已失效，请重新登录"),
    NO_PERMISSION("1105", "无权访问该资源"),
    ACCOUNT_DISABLED("1106", "账号已停用，请联系管理员"),

    // ---------------- 设备与测点 ----------------
    GATEWAY_NOT_FOUND("2101", "网关未登记，请先在设备台账中登记该网关"),
    GATEWAY_SIGN_INVALID("2102", "网关签名校验失败"),
    GATEWAY_LOCKED("2103", "该网关连续接入失败，已临时锁定"),
    DEVICE_CODE_DUPLICATE("2104", "设备编号已存在"),
    METRIC_NOT_FOUND("2105", "测点不存在或已停用"),
    GATEWAY_OFFLINE("2106", "网关当前离线，指令将在恢复后下发"),

    // ---------------- 采集与存储 ----------------
    PAYLOAD_INVALID("2201", "报文格式错误"),
    PAYLOAD_TOO_LARGE("2202", "单条报文超过 4 KB 限制"),
    PAYLOAD_EXPIRED("2203", "报文时间戳超出容差，已计入过期报文"),
    STORAGE_FAILED("2204", "时序数据写入失败，已进入重试队列"),
    DUPLICATE_PAYLOAD("2205", "重复报文，已按幂等规则丢弃"),

    // ---------------- 告警与处置 ----------------
    ALARM_NOT_FOUND("2301", "告警记录不存在"),
    ALARM_STATUS_ILLEGAL("2302", "告警状态不允许该操作"),
    HANDLE_DESC_TOO_SHORT("2303", "请选择处置结果并填写不少于 10 字的说明"),
    ALARM_ALREADY_HANDLED("2304", "该告警已被处置，请刷新后查看"),

    // ---------------- 数字孪生 ----------------
    COORD_OUT_OF_RANGE("2401", "坐标超出平面图范围（0—1）"),
    MODEL_NOT_READY("2402", "楼层模型或平面图尚未配置"),

    // ---------------- 系统管理 ----------------
    USER_EXISTS("2501", "登录账号已存在"),
    ROLE_NOT_FOUND("2502", "角色不存在"),
    EXPORT_FAILED("2503", "报表导出失败"),
    FILE_TYPE_NOT_ALLOWED("2504", "仅支持 jpg/png 且不超过 5 MB");

    private final String code;
    private final String message;

    ErrorCode(String code, String message) {
        this.code = code;
        this.message = message;
    }

    public String getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }
}
