package com.bjfu.lincao.common.security;

/** 未携带有效凭证。 */
public class UnauthenticatedException extends RuntimeException {
    public UnauthenticatedException(String message) {
        super(message);
    }
}
