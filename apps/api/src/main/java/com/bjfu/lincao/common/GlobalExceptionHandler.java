package com.bjfu.lincao.common;

import java.time.Instant;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 统一错误体：{ code, message, detail, traceId, timestamp }，见 docs/api/conventions.md §2。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    public record ErrorBody(String code, String message, String detail, String traceId, String timestamp) {
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorBody> handleBadRequest(IllegalArgumentException ex) {
        return build(HttpStatus.BAD_REQUEST, "COMMON_0001", ex.getMessage());
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorBody> handleBusiness(BusinessException ex) {
        return build(ex.getStatus(), ex.getCode(), ex.getMessage());
    }

    @ExceptionHandler(com.bjfu.lincao.common.security.UnauthenticatedException.class)
    public ResponseEntity<ErrorBody> handleUnauthenticated(
            com.bjfu.lincao.common.security.UnauthenticatedException ex) {
        return build(HttpStatus.UNAUTHORIZED, "COMMON_0401", ex.getMessage());
    }

    /** 路径不存在：不要被兜底成 500，明确回 404。 */
    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public ResponseEntity<ErrorBody> handleNotFound(
            org.springframework.web.servlet.resource.NoResourceFoundException ex) {
        return build(HttpStatus.NOT_FOUND, "COMMON_0404", "请求的接口不存在");
    }

    /** 请求体格式/类型不对：回 415 而不是兜底 500。 */
    @ExceptionHandler(org.springframework.web.HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ErrorBody> handleMediaType(
            org.springframework.web.HttpMediaTypeNotSupportedException ex) {
        return build(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "COMMON_0415", "请求体类型不支持，请使用 application/json");
    }

    /** 请求体缺失或 JSON 解析失败：回 400。 */
    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorBody> handleUnreadable(
            org.springframework.http.converter.HttpMessageNotReadableException ex) {
        return build(HttpStatus.BAD_REQUEST, "COMMON_0400", "请求体缺失或 JSON 格式错误");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorBody> handleOther(Exception ex) {
        // 不外泄堆栈，但必须留日志，否则线上只能看到"服务内部错误"
        org.slf4j.LoggerFactory.getLogger(GlobalExceptionHandler.class)
                .error("未处理异常", ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "COMMON_0500", "服务内部错误");
    }

    private ResponseEntity<ErrorBody> build(HttpStatus status, String code, String message) {
        ErrorBody body = new ErrorBody(
                code,
                message,
                null,
                UUID.randomUUID().toString().replace("-", "").substring(0, 12),
                Instant.now().toString());
        return ResponseEntity.status(status).body(body);
    }
}
