package com.agentforge.backend.modules.gateway.upstream;

import com.agentforge.backend.modules.gateway.util.TokenUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * OpenAI Chat Completions 上游协议，同时充当协议实现的<b>默认模板</b>。
 *
 * <p>请求与响应结构本身就是网关对下游的契约，因此除补 {@code stream_options} 与回写模型名外不做改写。
 *
 * <p>本类作为模板基类的价值在于：差异极小的协议（如 Xinference）继承它后只需覆写少量钩子，
 * 路径、鉴权、用量提取与字符统计等通用逻辑全部复用，避免出现大段复制粘贴。
 *
 * @author changlu
 */
public class OpenAiUpstreamProtocol implements UpstreamProtocol {

    public static final String CODE = "OPENAI";

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public String chatPath() {
        return "/chat/completions";
    }

    @Override
    public Map<String, String> authHeaders(String apiKey) {
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("Authorization", "Bearer " + apiKey);
        return headers;
    }

    @Override
    public ObjectNode prepareRequest(
            ObjectMapper json, ObjectNode upstream, boolean stream, int maxTokens) {
        if (stream) {
            // OpenAI 兼容口径：强制上游回传 usage，便于精确计量
            upstream.with("stream_options").put("include_usage", true);
        }
        return upstream;
    }

    @Override
    public ObjectNode normalizeResponse(
            ObjectMapper json, ObjectNode raw, String code, String id) {
        // 对客户端还原为请求侧模型名，不泄漏上游模型名
        raw.put("model", code);
        return raw;
    }

    @Override
    public StreamChunk normalizeChunk(
            ObjectMapper json, JsonNode chunk, String code, String id, int toolIndex) {
        if (!(chunk instanceof ObjectNode)) {
            return StreamChunk.skip(toolIndex);
        }
        ObjectNode outgoing = (ObjectNode) chunk;
        Map<String, Object> usage = null;
        JsonNode usageNode = outgoing.get("usage");
        if (usageNode != null && !usageNode.isNull()) {
            usage = TokenUtil.toMap(json, usageNode);
        }
        long chars = TokenUtil.outputChars(chunk);
        outgoing.put("model", code);
        return StreamChunk.of(outgoing, usage, false, chars, false, toolIndex);
    }
}
