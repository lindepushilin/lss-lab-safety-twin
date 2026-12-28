package com.hjc.lss.common.exception;

import com.hjc.lss.common.api.ErrorCode;

/**
 * 业务异常。
 *
 * <p>约定：controller 与 service 层遇到可预期的业务失败（如“告警已处置”“签名校验失败”）
 * 一律抛出本异常，由 {@link GlobalExceptionHandler} 统一转换为标准响应；
 * 不要在业务代码里手工拼装错误 JSON，也不要吞掉异常后返回 null。</p>
 *
 * <p>异常栈默认关闭（{@code writableStackTrace=false}）：业务异常属于流程分支，
 * 打印完整栈会淹没真正的技术异常日志。</p>
 */
public class BizException extends RuntimeException {

    private final ErrorCode errorCode;

    public BizException(ErrorCode errorCode) {
        super(errorCode.getMessage(), null, false, false);
        this.errorCode = errorCode;
    }

    /** 需要补充动态提示时使用，例如“账号已锁定，剩余 8 分钟” */
    public BizException(ErrorCode errorCode, String message) {
        super(message, null, false, false);
        this.errorCode = errorCode;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }
}
