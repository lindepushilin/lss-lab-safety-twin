package com.hjc.lss.common.exception;

import com.hjc.lss.common.api.ErrorCode;
import com.hjc.lss.common.api.Result;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.NoHandlerFoundException;

/**
 * 全局异常处理器。
 *
 * <p>职责：把各类异常统一转换为 {@code {code, message, data, traceId}} 响应（SRS 2.4（2）），
 * 让前端只处理一种响应格式；同时保证技术异常不把堆栈、SQL 语句暴露给用户。</p>
 *
 * <p>映射规则：</p>
 * <ul>
 *   <li>业务异常 → 对应业务码，HTTP 200（前端按 code 判断，避免浏览器把 4xx 当错误弹窗）；</li>
 *   <li>权限类业务异常 → HTTP 403，便于 Nginx 与压测工具统计；</li>
 *   <li>参数校验失败 → 取第一条字段错误，拼成“字段：原因”的中文短句（SRS 4.4（2））；</li>
 *   <li>未预期异常 → 记录完整堆栈（带 traceId），对外只返回“系统繁忙”。</li>
 * </ul>
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** 业务异常：可预期，按错误码返回 */
    @ExceptionHandler(BizException.class)
    public ResponseEntity<Result<Void>> handleBiz(BizException e, HttpServletRequest request) {
        ErrorCode code = e.getErrorCode();
        log.warn("业务异常 traceId={} uri={} code={} msg={}",
                request.getHeader("X-Trace-Id"), request.getRequestURI(), code.getCode(), e.getMessage());
        HttpStatus status = (code == ErrorCode.NO_PERMISSION) ? HttpStatus.FORBIDDEN : HttpStatus.OK;
        return ResponseEntity.status(status).body(Result.fail(code, e.getMessage()));
    }

    /** @RequestBody + @Valid 校验失败 */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public Result<Void> handleValid(MethodArgumentNotValidException e) {
        FieldError fieldError = e.getBindingResult().getFieldError();
        String message = fieldError == null
                ? ErrorCode.BAD_REQUEST.getMessage()
                : fieldError.getField() + "：" + fieldError.getDefaultMessage();
        return Result.fail(ErrorCode.BAD_REQUEST, message);
    }

    /** 表单/查询参数绑定失败 */
    @ExceptionHandler(BindException.class)
    public Result<Void> handleBind(BindException e) {
        FieldError fieldError = e.getBindingResult().getFieldError();
        String message = fieldError == null
                ? ErrorCode.BAD_REQUEST.getMessage()
                : fieldError.getField() + "：" + fieldError.getDefaultMessage();
        return Result.fail(ErrorCode.BAD_REQUEST, message);
    }

    /** 方法参数上的 @NotNull 等约束校验失败 */
    @ExceptionHandler(ConstraintViolationException.class)
    public Result<Void> handleConstraint(ConstraintViolationException e) {
        return Result.fail(ErrorCode.BAD_REQUEST, e.getMessage());
    }

    /** 缺少必填查询参数，属于前端调用错误，直接说明缺哪个参数 */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public Result<Void> handleMissingParam(MissingServletRequestParameterException e) {
        return Result.fail(ErrorCode.BAD_REQUEST, "缺少参数：" + e.getParameterName());
    }

    /** 上传超限：SRS 4.2（7）规定图片 ≤ 5 MB */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public Result<Void> handleUpload(MaxUploadSizeExceededException e) {
        return Result.fail(ErrorCode.FILE_TYPE_NOT_ALLOWED);
    }

    /** 404：application.yml 已开启 throw-exception-if-no-handler-found */
    @ExceptionHandler(NoHandlerFoundException.class)
    public Result<Void> handleNotFound(NoHandlerFoundException e) {
        return Result.fail(ErrorCode.NOT_FOUND);
    }

    /** 方法不支持，例如用 GET 调用只接受 POST 的处置接口 */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public Result<Void> handleMethod(HttpRequestMethodNotSupportedException e) {
        return Result.fail(ErrorCode.BAD_REQUEST, "不支持的请求方法：" + e.getMethod());
    }

    /** 兜底：技术异常统一记录 traceId + 堆栈，对外不泄露细节 */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<Void>> handleUnknown(Exception e, HttpServletRequest request) {
        log.error("未预期异常 uri={} traceId={}", request.getRequestURI(), request.getHeader("X-Trace-Id"), e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Result.fail(ErrorCode.INTERNAL_ERROR));
    }
}
