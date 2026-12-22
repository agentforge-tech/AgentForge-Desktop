package com.agentforge.backend.modules.gateway.upstream;

import com.agentforge.backend.modules.gateway.util.UpstreamUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Xinference 上游协议。
 *
 * <p>Xinference 的 Chat Completions 与 OpenAI 兼容（相同路径与 Bearer 鉴权），差异集中在推理控制：
 *
 * <ul>
 *   <li>请求侧：llama.cpp 引擎下需 {@code chat_template_kwargs.enable_thinking=false} 才能真正关闭思考；
 *       单独下发 {@code reasoning_effort=off} 在流式下会让服务端直接报错。
 *   <li>响应侧：该部署会把回答写进 {@code reasoning_content}、{@code content} 恒为空，
 *       需归位到 {@code content}，否则下游对话界面只显示「深度思考」而正文空白。
 * </ul>
 *
 * <p>继承 OpenAI 实现以复用路径、鉴权与用量统计，仅覆盖差异部分。
 *
 * @author changlu
 */
public class XinferenceUpstreamProtocol extends OpenAiUpstreamProtocol {

    public static final String CODE = "XINFERENCE";

    /**
     * 该部署默认开启思考会污染正文，网关统一按「关闭思考」转发。
     *
     * <p>不开放为渠道配置项，是因为在桌面端对话场景下「只有思考没有正文」纯属故障，不存在合理用例。
     */
    private static final boolean DISABLE_THINKING = true;

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public ObjectNode prepareRequest(
            ObjectMapper json, ObjectNode upstream, boolean stream, int maxTokens) {
        super.prepareRequest(json, upstream, stream, maxTokens);
        UpstreamUtil.applyXinferenceThinking(upstream, DISABLE_THINKING);
        return upstream;
    }

    @Override
    public ObjectNode normalizeResponse(
            ObjectMapper json, ObjectNode raw, String code, String id) {
        UpstreamUtil.relocateXinferenceReasoning(raw);
        return super.normalizeResponse(json, raw, code, id);
    }

    @Override
    public StreamChunk normalizeChunk(
            ObjectMapper json, JsonNode chunk, String code, String id, int toolIndex) {
        // 先按原样统计字符，再归位，保证计费口径不因字段搬移而变化
        StreamChunk result = super.normalizeChunk(json, chunk, code, id, toolIndex);
        if (result.outgoing != null) {
            UpstreamUtil.relocateXinferenceReasoning(result.outgoing);
        }
        return result;
    }
}
