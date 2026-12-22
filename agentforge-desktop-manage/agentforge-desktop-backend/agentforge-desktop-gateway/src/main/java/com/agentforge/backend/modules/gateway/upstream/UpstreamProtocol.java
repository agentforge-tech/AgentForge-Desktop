package com.agentforge.backend.modules.gateway.upstream;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 上游协议策略：把「渠道协议差异」收敛到一处。
 *
 * <p>网关在转发链路里原本用 {@code if (isAnthropic) ... else ...} 分支散落处理路径、鉴权、请求改写、
 * 响应归一与流式事件转换。新增一种协议就要在多处同步改动，容易漏改。这里用一个策略对象承载全部差异，
 * 转发层只依赖本接口。
 *
 * <p>各方法职责边界：
 *
 * <ul>
 *   <li>{@link #chatPath()} / {@link #authHeaders(String)}：如何打到上游
 *   <li>{@link #prepareRequest}：请求体需要如何改写（含流式开关、思考控制）
 *   <li>{@link #normalizeResponse}：非流式响应如何转成标准 OpenAI 语义
 *   <li>{@link #normalizeChunk}：流式分片如何转成标准 OpenAI 语义
 * </ul>
 *
 * <p>实现约定：所有实现必须无状态，注册表中以单例常量持有，可并发复用。跨帧状态（如工具调用序号）
 * 由调用方持有并通过参数传入传出。
 *
 * @author changlu
 */
public interface UpstreamProtocol {

    /** 协议标识，对应 {@code af_channel.protocol}。 */
    String code();

    /** 上游 chat 接口路径（相对 apiRoot）。 */
    String chatPath();

    /** 上游鉴权头。 */
    Map<String, String> authHeaders(String apiKey);

    /**
     * 改写转发前的请求体。
     *
     * @param json     处理器持有的 ObjectMapper
     * @param upstream 已替换模型名的请求体副本（就地修改）
     * @param stream   是否为流式请求
     * @param maxTokens 最大输出 token，供需要按协议重排参数的实现使用
     * @return 实际发给上游的请求体
     */
    ObjectNode prepareRequest(ObjectMapper json, ObjectNode upstream, boolean stream, int maxTokens);

    /**
     * 归一非流式响应。
     *
     * @param json  ObjectMapper
     * @param raw   上游原始响应
     * @param code  下游模型编码（需回写到 {@code model} 字段）
     * @param id    请求 id
     * @return 标准 OpenAI Chat Completions 结构
     */
    ObjectNode normalizeResponse(ObjectMapper json, ObjectNode raw, String code, String id);

    /**
     * 归一单个流式分片。
     *
     * @param json      ObjectMapper
     * @param chunk     上游分片
     * @param code      下游模型编码
     * @param id        请求 id
     * @param toolIndex 已出现的工具调用序号（跨分片状态）
     * @return 分片处理结果；{@code outgoing} 为 null 表示该分片不需要下发给客户端
     */
    StreamChunk normalizeChunk(
            ObjectMapper json, JsonNode chunk, String code, String id, int toolIndex);

    /**
     * 该协议是否要求请求体包含 {@code stream_options.include_usage}。
     *
     * <p>用于流式场景下补齐用量统计，不影响非流式。Anthropic 不接受该开关，返回 false。
     */
    default boolean supportsStreamUsage() {
        return true;
    }

    /**
     * 流式结束后是否需要由网关补发一帧用量。
     *
     * <p>OpenAI/Xinference 通过 {@code stream_options.include_usage} 由上游返回用量，无需补发；
     * Anthropic 不支持该开关，需在流末补一个 {@code choices=[]} 的用量帧，保持下游解析一致。
     *
     * @param requestPayload 下游原始请求体
     * @return true 表示需要补发
     */
    default boolean requiresTrailingUsage(JsonNode requestPayload) {
        return false;
    }

    /**
     * 构造补发的用量帧。
     *
     * @param json      ObjectMapper
     * @param code      下游模型编码
     * @param id        请求 id
     * @param usageNode 用量 JSON
     * @return 待下发的帧
     */
    default ObjectNode trailingUsageChunk(
            ObjectMapper json, String code, String id, ObjectNode usageNode) {
        ObjectNode frame = json.createObjectNode();
        frame.put("model", code);
        frame.set("choices", json.createArrayNode());
        frame.set("usage", usageNode);
        return frame;
    }

    /** 流式分片归一结果。 */
    final class StreamChunk {

        /** 需下发的分片；{@code null} 表示跳过该分片。 */
        public final ObjectNode outgoing;

        /** 该分片携带的用量；{@code null} 表示无。 */
        public final Map<String, Object> usage;

        /** 用量是否需与已有用量合并（如 Anthropic 的 message_delta）。 */
        public final boolean usageMerge;

        /** 该分片输出的字符数，用于 token 估算。 */
        public final long chars;

        /** 上游是否已声明流结束。 */
        public final boolean done;

        /** 更新后的工具调用序号。 */
        public final int toolIndex;

        private StreamChunk(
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

        public static StreamChunk of(
                ObjectNode outgoing,
                Map<String, Object> usage,
                boolean usageMerge,
                long chars,
                boolean done,
                int toolIndex) {
            return new StreamChunk(outgoing, usage, usageMerge, chars, done, toolIndex);
        }

        public static StreamChunk skip(int toolIndex) {
            return new StreamChunk(null, null, false, 0L, false, toolIndex);
        }
    }

    /** 空鉴权头，便于缺省实现。 */
    static Map<String, String> emptyHeaders() {
        return new LinkedHashMap<String, String>();
    }
}
