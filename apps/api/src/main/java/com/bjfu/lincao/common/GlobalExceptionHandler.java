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

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorBody> handleOther(Exception ex) {
        // 不外泄堆栈，只回可读信息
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
