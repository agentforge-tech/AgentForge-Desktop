package com.agentforge.backend.sdk.decoder;

import com.agentforge.backend.sdk.SdkException;
import com.agentforge.backend.sdk.domain.SdkResponse;

/** 后台 envelope 解包：校验 code 并提取 data，失败抛 SdkException。 */
public final class SdkResponseDecoder {
    private SdkResponseDecoder() {}

    public static <T> T unwrap(SdkResponse<T> response) {
        if (response == null) throw new SdkException("平台未返回数据", null);
        if (response.code == null || response.code != 200) {
            String msg = response.msg == null || response.msg.isEmpty() ? "平台请求失败" : response.msg;
            throw new SdkException(msg, response.code);
        }
        if (response.data == null) throw new SdkException("平台未返回数据", response.code);
        return response.data;
    }
}
