package com.hjc.lss.common.api;

import com.hjc.lss.common.web.TraceIdFilter;
import org.slf4j.MDC;

/**
 * 统一响应封装。
 *
 * <p>接口一律返回 {@code {code, message, data, traceId}}（SRS 2.4（4））：
 * <ul>
 *   <li>{@code code}：4 位数字，前两位标识模块，后两位为具体错误码，见 {@link ErrorCode}；</li>
 *   <li>{@code traceId}：一次请求的链路编号，与日志 MDC 中的值一致，便于按请求串联全链路日志；</li>
 *   <li>成功时 {@code code = 1000}，避免用 0 与“无返回”混淆。</li>
 * </ul>
 *
 * @param <T> 业务数据类型
 */
public class Result<T> {

    /** 业务码，1000 表示成功 */
    private String code;

    /** 面向用户的提示语，失败时必须是可直接展示的中文短句 */
    private String message;

    /** 业务数据，失败时为 null */
    private T data;

    /** 链路编号，取自 MDC，由 {@link TraceIdFilter} 写入 */
    private String traceId;

    public Result() {
    }

    public Result(String code, String message, T data) {
        this.code = code;
        this.message = message;
        this.data = data;
        this.traceId = MDC.get(TraceIdFilter.TRACE_ID);
    }

    /** 成功并携带数据 */
    public static <T> Result<T> ok(T data) {
        return new Result<>(ErrorCode.SUCCESS.getCode(), ErrorCode.SUCCESS.getMessage(), data);
    }

    /** 成功但无返回体 */
    public static <T> Result<T> ok() {
        return ok(null);
    }

    /** 失败：业务码 + 可直接展示的提示语 */
    public static <T> Result<T> fail(ErrorCode errorCode) {
        return new Result<>(errorCode.getCode(), errorCode.getMessage(), null);
    }

    /** 失败：允许覆盖提示语，用于补充“剩余可试次数”等动态信息 */
    public static <T> Result<T> fail(ErrorCode errorCode, String message) {
        return new Result<>(errorCode.getCode(), message, null);
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public T getData() {
        return data;
    }

    public void setData(T data) {
        this.data = data;
    }

    public String getTraceId() {
        return traceId;
    }

    public void setTraceId(String traceId) {
        this.traceId = traceId;
    }
}
