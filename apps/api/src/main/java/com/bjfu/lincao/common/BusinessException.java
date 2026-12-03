package com.bjfu.lincao.common;

import org.springframework.http.HttpStatus;

/**
 * 可预期的业务错误：携带 HTTP 状态与业务错误码，由 GlobalExceptionHandler 统一转成错误体。
 */
public class BusinessException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public BusinessException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }
}
