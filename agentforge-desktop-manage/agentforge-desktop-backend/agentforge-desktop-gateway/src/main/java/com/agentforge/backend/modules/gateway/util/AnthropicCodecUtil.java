package com.agentforge.backend.modules.gateway.util;

import com.agentforge.backend.common.platform.PlatformException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.Arrays;
import java.util.Map;

/**
 * Anthropic Messages 协议编解码器：负责 Anthropic ↔ OpenAI Chat Completions 双向转换，
 * 使网关对客户端始终只暴露统一的 OpenAI 口径，Anthropic 渠道差异对调用方无感。
 * 全部为纯函数（无 IO、无共享状态），便于单测与复用。
 *
 * @author changlu
 */
public final class AnthropicCodecUtil {

    private AnthropicCodecUtil() {}

    // ———————————————————————— 请求方向：OpenAI → Anthropic ————————————————————————

    /**
     * 将 OpenAI Chat Completions 请求体转换为 Anthropic /messages 请求体：
     * - system/developer 消息折叠为顶层 system 数组；
     * - 文本 / 图片 / 工具调用内容块一一映射；
     * - 仅透传双方共有的采样参数（temperature/top_p/stop）。
     */
    public static ObjectNode request(ObjectMapper json, ObjectNode req, int maxTokens) {
        ObjectNode out = json.createObjectNode();
        out.put("model", req.path("model").asText());
        out.put("max_tokens", maxTokens);
        out.put("stream", req.path("stream").asBoolean());
        for (String k : Arrays.asList("temperature", "top_p")) {
            if (req.has(k)) {
                out.set(k, req.get(k));
            }
        }
        if (req.has("stop")) {
            // stop 参数 Anthropic 只接受数组：单个字符串包装为数组
            out.set(
                    "stop_sequences",
                    req.get("stop").isArray()
                            ? req.get("stop")
                            : json.createArrayNode().add(req.get("stop")));
        }
        ArrayNode messages = json.createArrayNode(), system = json.createArrayNode();
        for (JsonNode m : req.path("messages")) {
            String role = m.path("role").asText();
            if (role.equals("system") || role.equals("developer")) {
                // system/developer 消息折叠进顶层 system 数组
                system.add(
                        json.createObjectNode()
                                .put("type", "text")
                                .put("text", m.path("content").asText()));
                continue;
            }
            ArrayNode content = json.createArrayNode();
            JsonNode raw = m.get("content");
            if (role.equals("tool")) {
                // 工具结果回传 → tool_result 内容块（Anthropic 要求角色归并为 user）
                content.add(
                        json.createObjectNode()
                                .put("type", "tool_result")
                                .put("tool_use_id", m.path("tool_call_id").asText())
                                .put(
                                        "content",
                                        raw == null
                                                ? ""
                                                : raw.isTextual() ? raw.asText() : raw.toString()));
                role = "user";
            } else {
                if (raw != null && raw.isTextual() && !raw.asText().isEmpty()) {
                    content.add(
                            json.createObjectNode()
                                    .put("type", "text")
                                    .put("text", raw.asText()));
                } else if (raw != null && raw.isArray()) {
                    // 多模态内容块：text 直接透传，image_url 拆解为 base64/url source
                    for (JsonNode part : raw) {
                        if (part.path("type").asText().equals("text")) {
                            content.add(part);
                        } else if (part.path("type").asText().equals("image_url")) {
                            content.add(image(json, part.path("image_url").path("url").asText()));
                        } else {
                            throw PlatformException.bad("该渠道不支持此内容类型");
                        }
                    }
                }
                // OpenAI tool_calls → Anthropic tool_use 内容块
                for (JsonNode tool : m.path("tool_calls")) {
                    content.add(toolUse(json, tool));
                }
            }
            messages.add(json.createObjectNode().put("role", role).set("content", content));
        }
        out.set("messages", messages);
        if (!system.isEmpty()) {
            out.set("system", system);
        }
        if (req.has("tools")) {
            out.set("tools", tools(json, req.path("tools")));
        }
        if (req.has("tool_choice")) {
            out.set("tool_choice", toolChoice(json, req.get("tool_choice")));
        }
        return out;
    }

    /** data URL（data:image/png;base64,...）/ http URL → Anthropic image source 结构。 */
    private static ObjectNode image(ObjectMapper json, String url) {
        ObjectNode source = json.createObjectNode();
        if (url.startsWith("data:")) {
            int sep = url.indexOf(";base64,");
            if (sep < 0) {
                throw PlatformException.bad("图片格式无效");
            }
            source.put("type", "base64")
                    .put("media_type", url.substring(5, sep))
                    .put("data", url.substring(sep + 8));
        } else {
            source.put("type", "url").put("url", url);
        }
        return json.createObjectNode().put("type", "image").set("source", source);
    }

    /** OpenAI tool_calls 项 → Anthropic tool_use 内容块（arguments 必须为合法 JSON）。 */
    private static ObjectNode toolUse(ObjectMapper json, JsonNode tool) {
        ObjectNode b =
                json.createObjectNode()
                        .put("type", "tool_use")
                        .put("id", tool.path("id").asText())
                        .put("name", tool.path("function").path("name").asText());
        try {
            b.set("input", json.readTree(tool.path("function").path("arguments").asText("{}")));
        } catch (Exception e) {
            throw PlatformException.bad("工具参数 JSON 无效");
        }
        return b;
    }

    /** OpenAI tools（function 包装）→ Anthropic tools（parameters 平铺为 input_schema）。 */
    private static ArrayNode tools(ObjectMapper json, JsonNode reqTools) {
        ArrayNode tools = json.createArrayNode();
        for (JsonNode t : reqTools) {
            JsonNode f = t.path("function");
            ObjectNode tool =
                    json.createObjectNode()
                            .put("name", f.path("name").asText())
                            .put("description", f.path("description").asText());
            tool.set(
                    "input_schema",
                    f.has("parameters")
                            ? f.get("parameters")
                            : json.createObjectNode().put("type", "object"));
            tools.add(tool);
        }
        return tools;
    }

    /** OpenAI tool_choice → Anthropic tool_choice（对象=指定工具；字符串映射 auto/any/none）。 */
    private static ObjectNode toolChoice(ObjectMapper json, JsonNode t) {
        ObjectNode choice = json.createObjectNode();
        if (t.isObject()) {
            choice.put("type", "tool").put("name", t.path("function").path("name").asText());
        } else {
            String v = t.asText();
            choice.put(
                    "type", v.equals("required") ? "any" : v.equals("none") ? "none" : "auto");
        }
        return choice;
    }

    // ———————————————————————— 响应方向：Anthropic → OpenAI ————————————————————————

    /** 将 Anthropic /messages 非流式响应还原为 OpenAI chat.completion 结构。 */
    public static ObjectNode response(ObjectMapper json, ObjectNode raw, String code, String id) {
        // 拼装 message：text 块合并为纯文本，tool_use 块还原为 OpenAI tool_calls
        ObjectNode msg = json.createObjectNode().put("role", "assistant");
        StringBuilder content = new StringBuilder();
        ArrayNode calls = json.createArrayNode();
        for (JsonNode b : raw.path("content")) {
            if (b.path("type").asText().equals("text")) {
                content.append(b.path("text").asText());
            } else if (b.path("type").asText().equals("tool_use")) {
                ObjectNode call =
                        json.createObjectNode()
                                .put("id", b.path("id").asText())
                                .put("type", "function");
                call.set(
                        "function",
                        json.createObjectNode()
                                .put("name", b.path("name").asText())
                                .put("arguments", b.path("input").toString()));
                calls.add(call);
            }
        }
        msg.put("content", content.toString());
        if (!calls.isEmpty()) {
            msg.set("tool_calls", calls);
        }
        // 复用 chunk 骨架改造为完整 chat.completion：delta 槽位替换为 message
        ObjectNode result =
                chunk(json, code, id, json.createObjectNode(), finish(raw.path("stop_reason").asText()));
        result.put("object", "chat.completion");
        ObjectNode choice = (ObjectNode) result.path("choices").get(0);
        choice.remove("delta");
        choice.set("message", msg);
        // usage 口径换算：Anthropic input_tokens 不含缓存部分，需并入 cache_read/cache_creation
        JsonNode u = raw.path("usage");
        long in =
                u.path("input_tokens").asLong()
                        + u.path("cache_read_input_tokens").asLong()
                        + u.path("cache_creation_input_tokens").asLong();
        long out = u.path("output_tokens").asLong();
        result.set(
                "usage",
                json.createObjectNode()
                        .put("prompt_tokens", in)
                        .put("completion_tokens", out)
                        .put("total_tokens", in + out));
        return result;
    }

    /**
     * 构造一条 OpenAI chat.completion.chunk 骨架（id/created/model + choices[0]）。
     * delta 与 finish_reason 由调用方填充：finish 为 null 时输出 finish_reason=null。
     */
    public static ObjectNode chunk(
            ObjectMapper json, String code, String id, ObjectNode delta, String finish) {
        ObjectNode n =
                json.createObjectNode()
                        .put("id", "chatcmpl-" + id)
                        .put("object", "chat.completion.chunk")
                        .put("created", System.currentTimeMillis() / 1000)
                        .put("model", code);
        ObjectNode choice = json.createObjectNode().put("index", 0);
        choice.set("delta", delta);
        if (finish == null) {
            choice.putNull("finish_reason");
        } else {
            choice.put("finish_reason", finish);
        }
        n.set("choices", json.createArrayNode().add(choice));
        return n;
    }

    /** Anthropic stop_reason → OpenAI finish_reason 口径映射。 */
    public static String finish(String stopReason) {
        if ("tool_use".equals(stopReason)) {
            return "tool_calls";
        }
        if ("max_tokens".equals(stopReason)) {
            return "length";
        }
        return "stop";
    }

    // ———————————————————————— 流式事件转换 ————————————————————————

    /** 单个 Anthropic SSE 事件的转换结果。 */
    public static final class StreamEvent {
        /** 待转发的 OpenAI chunk；null 表示该事件无需向客户端转发 */
        public final ObjectNode outgoing;
        /** usage 增量（可能为 null） */
        public final Map<String, Object> usage;
        /** true=合并到已有 usage（message_delta）；false=直接覆盖（message_start） */
        public final boolean usageMerge;
        /** 本事件新增的输出字符数（用于 token 估算） */
        public final long chars;
        /** 会话终止标记（message_stop） */
        public final boolean done;
        /** 工具调用块索引（content_block_start 递增），需回传参与下一事件转换 */
        public final int toolIndex;

        StreamEvent(
                ObjectNode outgoing,
                Map<String, Object> usage,
                boolean usageMerge,
                long chars,
                boolean done,
                int toolIndex) {
            this.outgoing = outgoing;
            this.usage = usage;
            this.usageMerge = usageMerge;
            this.chars = chars;
            this.done = done;
            this.toolIndex = toolIndex;
        }
    }

    /**
     * 将单个 Anthropic 流式事件转换为 OpenAI chunk：
     * - message_start：携带初始 usage，delta 仅含 role=assistant；
     * - content_block_start/delta：文本/思考/工具参数增量映射为 OpenAI delta；
     * - message_delta：stop_reason → finish_reason，usage 增量合并；
     * - message_stop：标记终止（仍会转发一个空 delta chunk，与原行为一致）；
     * - 其余事件（ping 等）：返回 outgoing=null，调用方跳过。
     *
     * @param toolIndex 上一次转换返回的工具块索引（首事件传 -1）
     */
    public static StreamEvent convertStreamEvent(
            ObjectMapper json, JsonNode node, String code, String id, int toolIndex) {
        String type = node.path("type").asText();
        ObjectNode delta = json.createObjectNode();
        String finish = null;
        boolean done = false;
        long chars = 0;
        Map<String, Object> usage = null;
        boolean usageMerge = false;
        if ("message_start".equals(type)) {
            usage = TokenUtil.toMap(json, node.path("message").get("usage"));
            delta.put("role", "assistant");
        } else if ("content_block_start".equals(type)) {
            JsonNode block = node.path("content_block");
            if (block.path("type").asText().equals("tool_use")) {
                // 新工具调用块：分配递增 index，先发 name，参数由后续 partial_json 增量补齐
                toolIndex++;
                ObjectNode tool = json.createObjectNode();
                tool.put("index", toolIndex);
                tool.put("id", block.path("id").asText());
                tool.put("type", "function");
                tool.set(
                        "function",
                        json.createObjectNode()
                                .put("name", block.path("name").asText())
                                .put("arguments", ""));
                delta.set("tool_calls", json.createArrayNode().add(tool));
            } else if (block.has("text")) {
                delta.put("content", block.path("text").asText());
                chars += block.path("text").asText().length();
            }
        } else if ("content_block_delta".equals(type)) {
            JsonNode d = node.path("delta");
            if (d.has("text")) {
                delta.put("content", d.path("text").asText());
                chars += d.path("text").asText().length();
            } else if (d.has("partial_json")) {
                // 工具参数增量：沿用当前工具块 index
                ObjectNode call = json.createObjectNode();
                call.put("index", toolIndex);
                call.set(
                        "function",
                        json.createObjectNode().put("arguments", d.path("partial_json").asText()));
                delta.set("tool_calls", json.createArrayNode().add(call));
                chars += d.path("partial_json").asText().length();
            } else if (d.has("thinking")) {
                // Anthropic thinking → OpenAI reasoning_content 口径
                delta.put("reasoning_content", d.path("thinking").asText());
                chars += d.path("thinking").asText().length();
            }
        } else if ("message_delta".equals(type)) {
            if (node.has("usage")) {
                usage = TokenUtil.toMap(json, node.get("usage"));
                usageMerge = true;
            }
            finish = finish(node.path("delta").path("stop_reason").asText());
        } else if ("message_stop".equals(type)) {
            done = true;
        } else {
            // ping 等无关事件：不转发
            return new StreamEvent(null, null, false, 0, false, toolIndex);
        }
        return new StreamEvent(chunk(json, code, id, delta, finish), usage, usageMerge, chars, done, toolIndex);
    }
}
