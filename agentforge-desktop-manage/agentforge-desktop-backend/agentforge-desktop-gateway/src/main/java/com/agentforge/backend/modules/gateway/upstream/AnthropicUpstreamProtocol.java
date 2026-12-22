package com.agentforge.backend.modules.gateway.upstream;

import com.agentforge.backend.modules.gateway.util.AnthropicCodecUtil;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Anthropic Messages 上游协议。
 *
 * <p>该协议与 OpenAI 结构差异最大，需要双向编解码：请求体转 Messages 结构、响应与流式事件转回
 * Chat Completions 结构。具体转换逻辑仍在 {@link AnthropicCodecUtil}（纯函数、无 IO/无状态），
 * 本类只负责把它接入统一策略。
 *
 * <p>Anthropic 不接受 {@code stream_options}，因此 {@link #supportsStreamUsage()} 返回 false，
 * 用量改由 {@code message_start}/{@code message_delta} 事件承载，流末由网关补发一帧用量。
 *
 * @author changlu
 */
public class AnthropicUpstreamProtocol implements UpstreamProtocol {

    public static final String CODE = "ANTHROPIC";

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public String chatPath() {
        return "/messages";
    }

    @Override
    public Map<String, String> authHeaders(String apiKey) {
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("x-api-key", apiKey);
        headers.put("anthropic-version", "2023-06-01");
        return headers;
    }

    /** Anthropic 不接受 stream_options，用量由事件承载后由网关补发。 */
    @Override
    public boolean supportsStreamUsage() {
        return false;
    }

    @Override
    public boolean requiresTrailingUsage(JsonNode requestPayload) {
        return requestPayload != null
                && requestPayload.path("stream_options").path("include_usage").asBoolean();
    }

    @Override
    public ObjectNode trailingUsageChunk(
            ObjectMapper json, String code, String id, ObjectNode usageNode) {
        ObjectNode meter = AnthropicCodecUtil.chunk(json, code, id, json.createObjectNode(), null);
        meter.set("choices", json.createArrayNode());
        meter.set("usage", usageNode);
        return meter;
    }

    @Override
    public ObjectNode prepareRequest(
            ObjectMapper json, ObjectNode upstream, boolean stream, int maxTokens) {
        return AnthropicCodecUtil.request(json, upstream, maxTokens);
    }

    @Override
    public ObjectNode normalizeResponse(
            ObjectMapper json, ObjectNode raw, String code, String id) {
        return AnthropicCodecUtil.response(json, raw, code, id);
    }

    @Override
    public StreamChunk normalizeChunk(
            ObjectMapper json, JsonNode chunk, String code, String id, int toolIndex) {
        AnthropicCodecUtil.StreamEvent event =
                AnthropicCodecUtil.convertStreamEvent(json, chunk, code, id, toolIndex);
        return StreamChunk.of(
                event.outgoing,
                event.usage,
                event.usageMerge,
                event.chars,
                event.done,
                event.toolIndex);
    }
}
