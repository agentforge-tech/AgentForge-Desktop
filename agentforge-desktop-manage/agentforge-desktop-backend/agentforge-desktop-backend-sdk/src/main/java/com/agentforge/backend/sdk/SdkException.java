package com.agentforge.backend.sdk;

/** SDK 统一异常：code 承载后台 envelope 业务码或 HTTP 状态码。 */
public class SdkException extends RuntimeException {
    private final Integer code;

    public SdkException(String message, Integer code) {
        super(message);
        this.code = code;
    }

    public Integer getCode() {
        return code;
    }

    public boolean isUnauthorized() {
        return code != null && (code == 401 || code == 403);
    }
}
