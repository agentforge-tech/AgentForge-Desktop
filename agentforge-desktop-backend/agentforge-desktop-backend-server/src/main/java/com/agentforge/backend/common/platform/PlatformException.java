package com.agentforge.backend.common.platform;

public class PlatformException extends RuntimeException {
    public final int status;
    public final String code;

    public PlatformException(int status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public static PlatformException bad(String message) {
        return new PlatformException(400, "INVALID_REQUEST", message);
    }
}
