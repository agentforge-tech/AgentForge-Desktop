package com.agentforge.backend.regression;

import com.agentforge.backend.modules.gateway.service.GatewayUpstreamException;
import com.agentforge.backend.modules.gateway.service.GatewayUpstreamException.Reason;
import com.agentforge.backend.modules.gateway.upstream.UpstreamProtocol;
import com.agentforge.backend.modules.gateway.upstream.UpstreamProtocols;
import com.agentforge.backend.modules.gateway.util.UpstreamUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 上游协议策略与 Xinference 适配的单元测试。
 *
 * <p>重构目标是把协议差异收敛到策略对象，因此按「同一接口、不同协议行为」断言，
 * 防止后续新增协议或调整某一种协议时破坏其他协议的语义。
 *
 * @author changlu
 */
class UpstreamProtocolRegressionTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void shouldResolveProtocolsCaseInsensitively() {
        assertEquals("OPENAI", UpstreamProtocols.of("openai").code());
        assertEquals("ANTHROPIC", UpstreamProtocols.of(" anthropic ").code());
        assertEquals("XINFERENCE", UpstreamProtocols.of("Xinference").code());
    }

    /** 未知与空协议回退 OpenAI，保证存量渠道不因协议名不规范而不可用。 */
    @Test
    void shouldFallbackToOpenAiForUnknownProtocol() {
        assertEquals("OPENAI", UpstreamProtocols.of("SOMETHING").code());
        assertEquals("OPENAI", UpstreamProtocols.of(null).code());
        assertEquals("OPENAI", UpstreamProtocols.of("   ").code());
    }

    @Test
    void shouldExposeAllSupportedProtocols() {
        assertTrue(UpstreamProtocols.supportedCodes().contains("OPENAI"));
        assertTrue(UpstreamProtocols.supportedCodes().contains("ANTHROPIC"));
        assertTrue(UpstreamProtocols.supportedCodes().contains("XINFERENCE"));
    }

    @Test
    void shouldUseDistinctEndpointsAndAuth() {
        UpstreamProtocol openai = UpstreamProtocols.of("OPENAI");
        UpstreamProtocol anthropic = UpstreamProtocols.of("ANTHROPIC");
        UpstreamProtocol xinference = UpstreamProtocols.of("XINFERENCE");

        assertEquals("/chat/completions", openai.chatPath());
        assertEquals("/messages", anthropic.chatPath());
        // Xinference 走 OpenAI 兼容路径
        assertEquals("/chat/completions", xinference.chatPath());

        assertEquals("Bearer k", openai.authHeaders("k").get("Authorization"));
        assertEquals("k", anthropic.authHeaders("k").get("x-api-key"));
        assertEquals("2023-06-01", anthropic.authHeaders("k").get("anthropic-version"));
        assertEquals("Bearer k", xinference.authHeaders("k").get("Authorization"));
    }

    @Test
    void shouldOnlyAnthropicOptOutOfStreamUsage() {
        assertTrue(UpstreamProtocols.of("OPENAI").supportsStreamUsage());
        assertTrue(UpstreamProtocols.of("XINFERENCE").supportsStreamUsage());
        assertFalse(UpstreamProtocols.of("ANTHROPIC").supportsStreamUsage());
    }

    @Test
    void shouldAddStreamUsageOptionForOpenAiFamily() {
        ObjectNode payload = JSON.createObjectNode().put("model", "m").put("stream", true);

        ObjectNode prepared =
                UpstreamProtocols.of("XINFERENCE").prepareRequest(JSON, payload, true, 128);

        assertTrue(prepared.get("stream_options").get("include_usage").asBoolean());
    }

    @Test
    void shouldNotAddStreamUsageOptionWhenNotStreaming() {
        ObjectNode payload = JSON.createObjectNode().put("model", "m");

        ObjectNode prepared = UpstreamProtocols.of("OPENAI").prepareRequest(JSON, payload, false, 128);

        assertFalse(prepared.has("stream_options"));
    }

    /** Xinference 关闭思考后，分片里的 reasoning 要归位到 content。 */
    @Test
    void shouldRelocateReasoningForXinferenceChunk() throws Exception {
        ObjectNode chunk =
                (ObjectNode)
                        JSON.readTree(
                                "{\"choices\":[{\"delta\":{\"content\":null,"
                                        + "\"reasoning_content\":\"你好呀\"}}]}");

        UpstreamProtocol.StreamChunk result =
                UpstreamProtocols.of("XINFERENCE").normalizeChunk(JSON, chunk, "m", "id", -1);

        assertNotNull(result.outgoing);
        assertEquals(
                "你好呀",
                result.outgoing.get("choices").get(0).get("delta").get("content").asText());
        assertNull(
                result.outgoing
                        .get("choices")
                        .get(0)
                        .get("delta")
                        .get("reasoning_content")
                        .textValue());
        assertEquals("m", result.outgoing.get("model").asText());
    }

    /** OpenAI 协议不应改动 reasoning_content，思考内容原样透传。 */
    @Test
    void shouldKeepReasoningForOpenAiChunk() throws Exception {
        ObjectNode chunk =
                (ObjectNode)
                        JSON.readTree(
                                "{\"choices\":[{\"delta\":{\"content\":null,"
                                        + "\"reasoning_content\":\"思考\"}}]}");

        UpstreamProtocol.StreamChunk result =
                UpstreamProtocols.of("OPENAI").normalizeChunk(JSON, chunk, "m", "id", -1);

        assertNotNull(result.outgoing.get("choices").get(0).get("delta").get("reasoning_content"));
        assertTrue(result.outgoing.get("choices").get(0).get("delta").get("content").isNull());
    }

    /** 用量必须被策略捕获，否则计费会算成 0。 */
    @Test
    void shouldCaptureUsageFromChunk() throws Exception {
        ObjectNode chunk =
                (ObjectNode)
                        JSON.readTree(
                                "{\"choices\":[],\"usage\":{\"prompt_tokens\":5,"
                                        + "\"completion_tokens\":7,\"total_tokens\":12}}");

        UpstreamProtocol.StreamChunk result =
                UpstreamProtocols.of("OPENAI").normalizeChunk(JSON, chunk, "m", "id", -1);

        assertNotNull(result.usage);
        assertEquals(12, ((Number) result.usage.get("total_tokens")).intValue());
    }

    @Test
    void shouldCountOutputCharsForBilling() throws Exception {
        ObjectNode chunk =
                (ObjectNode) JSON.readTree("{\"choices\":[{\"delta\":{\"content\":\"12345\"}}]}");

        UpstreamProtocol.StreamChunk result =
                UpstreamProtocols.of("OPENAI").normalizeChunk(JSON, chunk, "m", "id", -1);

        assertEquals(5L, result.chars);
    }

    /** 仅 Anthropic 需要在流末补发用量帧。 */
    @Test
    void shouldOnlyAnthropicRequireTrailingUsage() {
        ObjectNode req = JSON.createObjectNode();
        req.putObject("stream_options").put("include_usage", true);

        assertTrue(UpstreamProtocols.of("ANTHROPIC").requiresTrailingUsage(req));
        assertFalse(UpstreamProtocols.of("OPENAI").requiresTrailingUsage(req));
        assertFalse(UpstreamProtocols.of("XINFERENCE").requiresTrailingUsage(req));
    }

    @Test
    void shouldBuildTrailingUsageFrameWithoutChoices() {
        ObjectNode usage = JSON.createObjectNode().put("total_tokens", 12);

        ObjectNode frame = UpstreamProtocols.of("ANTHROPIC").trailingUsageChunk(JSON, "m", "id", usage);

        assertNotNull(frame.get("usage"));
        assertEquals(0, frame.get("choices").size());
    }

    /** 非流式响应归一：OpenAI 家族仅回写模型名，Anthropic 需整体转结构。 */
    @Test
    void shouldNormalizeNonStreamingResponses() throws Exception {
        ObjectNode openai =
                (ObjectNode)
                        JSON.readTree(
                                "{\"choices\":[{\"message\":{\"content\":\"hi\"}}],\"model\":\"up\"}");
        ObjectNode normalized =
                UpstreamProtocols.of("OPENAI").normalizeResponse(JSON, openai, "downstream", "id");
        assertEquals("downstream", normalized.get("model").asText());

        ObjectNode anthropic =
                (ObjectNode)
                        JSON.readTree(
                                "{\"type\":\"message\",\"content\":[{\"type\":\"text\",\"text\":\"hi\"}],"
                                        + "\"stop_reason\":\"end_turn\",\"usage\":{\"input_tokens\":1,"
                                        + "\"output_tokens\":1}}");
        ObjectNode converted =
                UpstreamProtocols.of("ANTHROPIC").normalizeResponse(JSON, anthropic, "m", "id");
        assertEquals("hi", converted.get("choices").get(0).get("message").get("content").asText());
    }

    @Test
    void shouldClassifyXinferenceAsOpenAiCompatible() {
        assertTrue(UpstreamUtil.isXinference("XINFERENCE"));
        assertFalse(UpstreamUtil.isAnthropic("XINFERENCE"), "Xinference 不应被识别为 Anthropic");

        assertEquals("/chat/completions", UpstreamUtil.chatPath("XINFERENCE"));
        assertTrue(UpstreamUtil.authHeaders("XINFERENCE", "k").containsKey("Authorization"));
        assertFalse(UpstreamUtil.authHeaders("XINFERENCE", "k").containsKey("x-api-key"));
    }

    @Test
    void shouldNormalizeXinferenceBaseUrl() {
        String expected = "http://172.16.122.66:9997/v1/chat/completions";
        assertEquals(
                expected,
                UpstreamUtil.apiRoot("http://172.16.122.66:9997")
                        + UpstreamUtil.chatPath("XINFERENCE"));
        assertEquals(
                expected,
                UpstreamUtil.apiRoot("http://172.16.122.66:9997/")
                        + UpstreamUtil.chatPath("XINFERENCE"));
        assertEquals(
                expected,
                UpstreamUtil.apiRoot("http://172.16.122.66:9997/v1")
                        + UpstreamUtil.chatPath("XINFERENCE"));
        assertEquals(
                expected,
                UpstreamUtil.apiRoot("http://172.16.122.66:9997/v1/")
                        + UpstreamUtil.chatPath("XINFERENCE"));
    }

    @Test
    void shouldInjectThinkingDisabledIntoPayload() {
        ObjectNode payload = JSON.createObjectNode();
        payload.put("model", "m");

        UpstreamUtil.applyXinferenceThinking(payload, true);

        assertEquals("off", payload.get("reasoning_effort").asText());
        assertFalse(payload.get("chat_template_kwargs").get("enable_thinking").asBoolean());
    }

    @Test
    void shouldNotOverrideExplicitThinkingParams() {
        ObjectNode payload = JSON.createObjectNode();
        payload.put("reasoning_effort", "high");
        payload.putObject("chat_template_kwargs").put("enable_thinking", true);

        UpstreamUtil.applyXinferenceThinking(payload, true);

        assertEquals("high", payload.get("reasoning_effort").asText());
        assertTrue(payload.get("chat_template_kwargs").get("enable_thinking").asBoolean());
    }

    @Test
    void shouldNotInjectWhenThinkingEnabled() {
        ObjectNode payload = JSON.createObjectNode();

        UpstreamUtil.applyXinferenceThinking(payload, false);

        assertFalse(payload.has("reasoning_effort"));
        assertFalse(payload.has("chat_template_kwargs"));
    }

    @Test
    void shouldKeepExistingContentWhenRelocating() throws Exception {
        ObjectNode chunk =
                (ObjectNode)
                        JSON.readTree(
                                "{\"choices\":[{\"delta\":{\"content\":\"正常正文\","
                                        + "\"reasoning_content\":\"思考\"}}]}");

        UpstreamUtil.relocateXinferenceReasoning(chunk);

        JsonNode delta = chunk.get("choices").get(0).get("delta");
        assertEquals("正常正文", delta.get("content").asText());
        assertEquals("思考", delta.get("reasoning_content").asText());
    }

    @Test
    void shouldRelocateNonStreamingReasoningToContent() throws Exception {
        ObjectNode body =
                (ObjectNode)
                        JSON.readTree(
                                "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"\","
                                        + "\"reasoning_content\":\"哈喽！有什么可以帮你？\"}}]}");

        UpstreamUtil.relocateXinferenceReasoning(body);

        JsonNode message = body.get("choices").get(0).get("message");
        assertEquals("哈喽！有什么可以帮你？", message.get("content").asText());
        assertTrue(message.get("reasoning_content").isNull());
    }

    @Test
    void shouldTolerateChunkWithoutChoices() throws Exception {
        ObjectNode chunk =
                (ObjectNode) JSON.readTree("{\"choices\":[],\"usage\":{\"total_tokens\":5}}");

        UpstreamUtil.relocateXinferenceReasoning(chunk);

        assertEquals(5, chunk.get("usage").get("total_tokens").asInt());
    }

    /** 配置类错误不参与熔断，否则可定位的配置问题会被掩盖成容量问题。 */
    @Test
    void shouldTreatAuthAndModelErrorsAsConfigurationErrors() {
        assertTrue(Reason.AUTHENTICATION_FAILED.isConfigurationError());
        assertTrue(Reason.PERMISSION_DENIED.isConfigurationError());
        assertTrue(Reason.MODEL_NOT_FOUND.isConfigurationError());
        assertTrue(Reason.ENDPOINT_OR_MODEL_NOT_FOUND.isConfigurationError());
        assertTrue(Reason.INVALID_REQUEST.isConfigurationError());
    }

    /** 上游临时不可用属于健康度问题，必须继续参与熔断，否则故障渠道会被持续打。 */
    @Test
    void shouldNotTreatTransientErrorsAsConfigurationErrors() {
        assertFalse(Reason.UPSTREAM_UNAVAILABLE.isConfigurationError());
        assertFalse(Reason.TIMEOUT.isConfigurationError());
        assertFalse(Reason.CONNECTION_FAILED.isConfigurationError());
        assertFalse(Reason.RATE_LIMITED.isConfigurationError());
        assertFalse(Reason.INCOMPLETE_STREAM.isConfigurationError());
        assertFalse(Reason.GATEWAY_FAILURE.isConfigurationError());
    }

    /**
     * 请求级错误不参与熔断。
     *
     * <p>线上事故：会话上下文超过上游 n_ctx，Xinference 返回 200 + 流内 error（判为 INVALID_RESPONSE），
     * 唯一渠道被熔断 30 秒，期间整组 503「暂无可用渠道」——渠道本身是健康的。
     */
    @Test
    void shouldTreatRequestScopedErrorsAsNonCircuitBreaking() {
        assertTrue(Reason.CONTEXT_TOO_LONG.isRequestScopedError());
        assertTrue(Reason.INVALID_RESPONSE.isRequestScopedError());
        assertFalse(Reason.CONTEXT_TOO_LONG.isConfigurationError());
        assertFalse(Reason.INVALID_RESPONSE.isConfigurationError());
    }

    /** 熔断判定：配置错误与请求级错误都不熔断，渠道级故障必须熔断。 */
    @Test
    void shouldCircuitOnlyOnChannelLevelFailures() {
        assertFalse(
                new GatewayUpstreamException("req-c1", 401, Reason.AUTHENTICATION_FAILED)
                        .shouldCircuitChannel());
        assertFalse(
                new GatewayUpstreamException("req-c2", 200, Reason.CONTEXT_TOO_LONG)
                        .shouldCircuitChannel());
        assertFalse(
                new GatewayUpstreamException("req-c3", 200, Reason.INVALID_RESPONSE)
                        .shouldCircuitChannel());
        assertTrue(
                new GatewayUpstreamException("req-c4", 503, Reason.UPSTREAM_UNAVAILABLE)
                        .shouldCircuitChannel());
        assertTrue(
                new GatewayUpstreamException("req-c5", null, Reason.CONNECTION_FAILED)
                        .shouldCircuitChannel());
    }

    /** 上游响应片段自动压缩换行并截断，避免日志与 log_info 膨胀。 */
    @Test
    void shouldTruncateAndCompactUpstreamSnapshot() {
        StringBuilder huge = new StringBuilder();
        for (int i = 0; i < 5000; i++) {
            huge.append(i % 2 == 0 ? "x" : "\n");
        }
        GatewayUpstreamException exception =
                new GatewayUpstreamException("req-s1", 500, Reason.UPSTREAM_UNAVAILABLE);
        assertNull(exception.upstreamSnapshot());
        exception.withUpstreamSnapshot(huge.toString());
        String snapshot = exception.upstreamSnapshot();
        assertNotNull(snapshot);
        assertFalse(snapshot.contains("\n"));
        assertTrue(snapshot.endsWith("...(truncated)"));
        assertTrue(snapshot.length() <= 2048 + "...(truncated)".length());

        // 空值安全：null 快照不影响已有快照与后续判定
        assertNull(
                new GatewayUpstreamException("req-s2", 500, Reason.UPSTREAM_UNAVAILABLE)
                        .withUpstreamSnapshot(null)
                        .upstreamSnapshot());
    }

    /** HTTP 错误响应保留响应体快照，同时仍能识别嵌套 error 结构里的错误原因。 */
    @Test
    void shouldKeepSnapshotAndReasonFromHttpErrorBody() throws Exception {
        byte[] body =
                ("{\"error\":{\"message\":\"context length exceeded\","
                                + "\"type\":\"invalid_request_error\","
                                + "\"code\":\"context_length_exceeded\"}}")
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8);
        GatewayUpstreamException exception =
                GatewayUpstreamException.http(
                        "req-h1", 400, new java.io.ByteArrayInputStream(body), JSON);
        assertEquals(Reason.CONTEXT_TOO_LONG, reasonOf(exception));
        assertEquals(Integer.valueOf(400), exception.upstreamStatus());
        assertTrue(exception.upstreamSnapshot().contains("context length exceeded"));
        assertFalse(exception.shouldCircuitChannel());
        assertFalse(exception.isConfigurationError());
    }

    /** 协议错误（流内 error 帧）保留原始帧，便于定位上游故障。 */
    @Test
    void shouldKeepSnapshotFromProtocolErrorBody() throws Exception {
        JsonNode frame =
                JSON.readTree(
                        "{\"error\":{\"message\":\"context window full\","
                                + "\"code\":\"context_length_exceeded\"}}");
        GatewayUpstreamException exception =
                GatewayUpstreamException.protocol("req-p1", frame);
        assertEquals(Reason.CONTEXT_TOO_LONG, reasonOf(exception));
        assertNull(exception.upstreamStatus());
        assertTrue(exception.upstreamSnapshot().contains("context window full"));
        assertFalse(exception.shouldCircuitChannel());
    }

    /** 无 error 节点的协议错误按 INVALID_RESPONSE 处理，且同样不熔断。 */
    @Test
    void shouldFallbackToInvalidResponseForUnknownProtocolError() throws Exception {
        JsonNode frame = JSON.readTree("{\"type\":\"error\",\"message\":\"bad frame\"}");
        GatewayUpstreamException exception = GatewayUpstreamException.protocol("req-p2", frame);
        assertEquals(Reason.INVALID_RESPONSE, reasonOf(exception));
        assertTrue(exception.isRequestScopedError());
        assertFalse(exception.shouldCircuitChannel());
        assertNotNull(exception.upstreamSnapshot());
    }

    private static Reason reasonOf(GatewayUpstreamException exception) {
        for (Reason reason : Reason.values()) {
            if (reason.name().equals(exception.reasonName())) {
                return reason;
            }
        }
        return null;
    }
}
