package com.agentforge.backend.modules.gateway.util;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 上游渠道寻址、鉴权与无状态改写工具：根地址归一化 + 按协议生成鉴权头/接口路径 + Xinference 推理控制。
 *
 * <p>协议差异的「策略化」承载在 {@code gateway.upstream.UpstreamProtocol} 系列实现里，本类只保留
 * 与协议对象无关的纯函数工具（判据、地址、参数字段搬移），避免两处同时演进导致语义漂移。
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
     * 是否为 Xinference 协议。
     *
     * <p>Xinference 的 Chat Completions 与 OpenAI 兼容（相同路径与 Bearer 鉴权），差别只在推理控制：
     * llama.cpp 引擎下需要 {@code chat_template_kwargs.enable_thinking=false} 才能真正关闭思考，
     * 否则该部署会把回答写进 {@code reasoning_content}、正文为空。
     */
    public static boolean isXinference(String protocol) {
        return "XINFERENCE".equals(protocol);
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

    /**
     * 为 Xinference 请求体补充关闭思考的参数。
     *
     * <p>采用就地修改而非重建：网关对请求体是透传语义，仅在缺少对应字段时补默认值，
     * 调用方显式传入的思考参数优先级更高。
     *
     * <p>同时下发两个参数是为了覆盖不同推理引擎：{@code reasoning_effort} 覆盖支持该参数的实现，
     * {@code chat_template_kwargs.enable_thinking} 覆盖 llama.cpp 类引擎，任一失效仍有兜底。
     *
     * @param payload  请求体（可为 null）
     * @param disabled 是否关闭思考
     */
    public static void applyXinferenceThinking(ObjectNode payload, boolean disabled) {
        if (payload == null || !disabled) {
            return;
        }
        if (!payload.hasNonNull("reasoning_effort")) {
            payload.put("reasoning_effort", "off");
        }
        JsonNode existing = payload.get("chat_template_kwargs");
        ObjectNode kwargs;
        if (existing instanceof ObjectNode) {
            kwargs = (ObjectNode) existing;
        } else {
            kwargs = payload.putObject("chat_template_kwargs");
        }
        if (!kwargs.hasNonNull("enable_thinking")) {
            kwargs.put("enable_thinking", false);
        }
    }

    /**
     * 将 Xinference 响应里的 {@code reasoning_content} 归位到 {@code content}。
     *
     * <p>该部署（llama.cpp 引擎 + GGUF）在流式路径下即使请求关闭思考，仍把回答写进
     * {@code reasoning_content}、{@code content} 恒为空。网关若原样透传，下游对话界面只会显示
     * 「深度思考」而正文空白，因此这里统一归位，保证下游拿到标准 OpenAI 语义。
     *
     * <p>仅处理 content 为空、reasoning 非空的分片；已有正文的分片不动，避免覆盖正常内容。
     *
     * <p>同时兼容流式分片（{@code choices[].delta}）与非流式响应（{@code choices[].message}）。
     *
     * @param chunk 上游响应或分片（就地修改）
     */
    public static void relocateXinferenceReasoning(ObjectNode chunk) {
        if (chunk == null) {
            return;
        }
        JsonNode choices = chunk.get("choices");
        if (choices == null || !choices.isArray()) {
            return;
        }
        for (JsonNode choice : choices) {
            if (!(choice instanceof ObjectNode)) {
                continue;
            }
            ObjectNode choiceNode = (ObjectNode) choice;
            JsonNode delta = choiceNode.get("delta");
            if (delta instanceof ObjectNode) {
                relocateReasoning((ObjectNode) delta);
            }
            JsonNode message = choiceNode.get("message");
            if (message instanceof ObjectNode) {
                relocateReasoning((ObjectNode) message);
            }
        }
    }

    private static void relocateReasoning(ObjectNode holder) {
        JsonNode reasoning = holder.get("reasoning_content");
        if (reasoning == null || !reasoning.isTextual() || reasoning.asText().isEmpty()) {
            return;
        }
        JsonNode content = holder.get("content");
        boolean contentEmpty =
                content == null
                        || content.isNull()
                        || !content.isTextual()
                        || content.asText().isEmpty();
        if (!contentEmpty) {
            return;
        }
        holder.put("content", reasoning.asText());
        holder.putNull("reasoning_content");
    }
}
