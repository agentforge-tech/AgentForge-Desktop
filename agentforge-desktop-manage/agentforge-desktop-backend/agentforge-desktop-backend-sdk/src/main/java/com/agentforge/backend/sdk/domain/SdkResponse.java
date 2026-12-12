package com.agentforge.backend.sdk.domain;

/** 后台统一响应 envelope：{code, msg, data}。 */
public class SdkResponse<T> {
    public Integer code;
    public String msg;
    public T data;
}
