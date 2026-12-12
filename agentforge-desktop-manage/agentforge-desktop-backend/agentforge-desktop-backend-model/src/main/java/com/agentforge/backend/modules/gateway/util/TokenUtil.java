package com.agentforge.backend.modules.gateway.util;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Arrays;
import java.util.Map;

/**
 * Token 口径工具：字符级估算、输出字符统计与 usage 结构取值。
 * 网关（GatewayService）与计费（GatewayBillingServiceImpl）共用的数值口径全部收敛在此，
 * 避免两侧单独实现导致口径漂移。
 *
 * @author changlu
 */
public final class TokenUtil {

    private TokenUtil() {}

    /**
     * ~4 字符 ≈ 1 token 的粗略估算（用于上游缺失 usage 时的兜底计量）。
     * 结果收敛到 int 正数范围。
     */
    public static int estimate(long chars) {
        return (int) Math.min(Integer.MAX_VALUE, (chars + 3) / 4);
    }

    /**
     * 统计 OpenAI 格式补全结果的输出字符数：
     * 正文 content + 推理字段（reasoning_content/reasoning）+ 工具调用 arguments。
     * 兼容非流式（message）与流式（delta）两种结构。
     */
    public static long outputChars(JsonNode node) {
        long count = 0;
        for (JsonNode choice : node.path("choices")) {
            JsonNode msg = choice.has("delta") ? choice.path("delta") : choice.path("message");
            for (String field : Arrays.asList("content", "reasoning_content", "reasoning")) {
                count += msg.path(field).asText("").length();
            }
            for (JsonNode tool : msg.path("tool_calls")) {
                count += tool.path("function").path("arguments").asText("").length();
            }
        }
        return count;
    }

    /** JsonNode usage 对象转 Map；入参为 null 或非对象时返回 null。 */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> toMap(ObjectMapper json, JsonNode n) {
        return n == null || !n.isObject()
                ? null
                : (Map<String, Object>) json.convertValue(n, Map.class);
    }

    /**
     * 从 usage Map 中依次尝试多个 key，返回第一个数值型取值（负数归零）；
     * 均不满足时返回 0。用于兼容 OpenAI / Anthropic 两套字段命名。
     */
    public static long number(Map<String, Object> m, String... keys) {
        for (String k : keys) {
            if (m.get(k) instanceof Number) {
                return Math.max(0, ((Number) m.get(k)).longValue());
            }
        }
        return 0;
    }
}
