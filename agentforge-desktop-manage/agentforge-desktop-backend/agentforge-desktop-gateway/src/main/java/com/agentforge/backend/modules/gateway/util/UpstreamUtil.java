package com.agentforge.backend.modules.gateway.util;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 上游渠道寻址与鉴权工具：根地址归一化 + 按协议生成鉴权头/接口路径。
 * 渠道接入的"协议差异"全部收敛在这里，网关主流程不再感知各协议细节。
 *
 * @author changlu
 */
public final class UpstreamUtil {

    private UpstreamUtil() {}

    /** 是否为 Anthropic 协议渠道（其余一律按 OpenAI 兼容口径处理）。 */
    public static boolean isAnthropic(String protocol) {
        return "ANTHROPIC".equals(protocol);
    }

    /**
     * 渠道根地址归一化：去掉尾部斜杠；未以 /vN 结尾时补 /v1（OpenAI 兼容约定）。
     * 例：https://api.x.com/ → https://api.x.com/v1；https://api.x.com/v4 原样保留。
     */
    public static String apiRoot(String baseUrl) {
        String root = baseUrl.replaceAll("/+$", "");
        if (!root.matches(".*/v\\d+")) {
            root += "/v1";
        }
        return root;
    }

    /** 各协议的对话接口路径：Anthropic 走 /messages，其余走 /chat/completions。 */
    public static String chatPath(String protocol) {
        return isAnthropic(protocol) ? "/messages" : "/chat/completions";
    }

    /**
     * 按渠道协议生成鉴权请求头：
     * Anthropic 用 x-api-key + anthropic-version；OpenAI 兼容口径用 Bearer Token。
     */
    public static Map<String, String> authHeaders(String protocol, String apiKey) {
        Map<String, String> headers = new LinkedHashMap<String, String>();
        if (isAnthropic(protocol)) {
            headers.put("x-api-key", apiKey);
            headers.put("anthropic-version", "2023-06-01");
        } else {
            headers.put("Authorization", "Bearer " + apiKey);
        }
        return headers;
    }
}
