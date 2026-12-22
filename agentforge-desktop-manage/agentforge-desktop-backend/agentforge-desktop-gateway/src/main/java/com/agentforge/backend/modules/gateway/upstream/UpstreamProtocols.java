package com.agentforge.backend.modules.gateway.upstream;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 上游协议策略注册表。
 *
 * <p>按 {@code af_channel.protocol} 取对应策略。协议名大小写不敏感，未知协议回退到 OpenAI——
 * 这与历史行为一致（OpenAI 兼容服务是绝对多数），避免存量渠道因协议名不规范而不可用。
 *
 * @author changlu
 */
public final class UpstreamProtocols {

    private static final Map<String, UpstreamProtocol> REGISTRY;

    /** 未识别协议时使用的兜底策略。 */
    private static final UpstreamProtocol FALLBACK = new OpenAiUpstreamProtocol();

    static {
        Map<String, UpstreamProtocol> registry = new LinkedHashMap<String, UpstreamProtocol>();
        register(registry, new OpenAiUpstreamProtocol());
        register(registry, new AnthropicUpstreamProtocol());
        register(registry, new XinferenceUpstreamProtocol());
        REGISTRY = Collections.unmodifiableMap(registry);
    }

    private UpstreamProtocols() {}

    private static void register(Map<String, UpstreamProtocol> registry, UpstreamProtocol protocol) {
        registry.put(protocol.code(), protocol);
    }

    /**
     * 按协议名取策略。
     *
     * @param protocol 渠道协议，可为 null
     * @return 对应策略，永不为 null
     */
    public static UpstreamProtocol of(String protocol) {
        if (protocol == null || protocol.trim().isEmpty()) {
            return FALLBACK;
        }
        UpstreamProtocol found = REGISTRY.get(protocol.trim().toUpperCase(Locale.ROOT));
        return found == null ? FALLBACK : found;
    }

    /** 可用协议编码（新增协议时前端选项与后端校验以此为准）。 */
    public static Set<String> supportedCodes() {
        return REGISTRY.keySet();
    }
}
