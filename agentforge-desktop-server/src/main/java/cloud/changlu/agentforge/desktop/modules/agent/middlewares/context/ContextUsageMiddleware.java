package cloud.changlu.agentforge.desktop.modules.agent.middlewares.context;

import cloud.changlu.agentforge.agent.component.middleware.IStreamingIAgentMiddleware;
import cloud.changlu.agentforge.agent.domain.pojo.AgentChatContext;
import cloud.changlu.agentforge.desktop.modules.agent.protocal.processor.AgentContextUsageProcessor;
import cloud.changlu.agentforge.desktop.modules.chat.middleware.ServiceStreamingMiddleware;
import cloud.changlu.agentforge.desktop.modules.chat.middleware.SessionLifecycleMiddleware;
import cloud.changlu.agentforge.desktop.modules.trace.middleware.DesktopTraceMiddleware;
import cloud.changlu.agentforge.model.chat.request.ChatRequest;
import cloud.changlu.agentforge.model.chat.response.ChatResponse;
import cloud.changlu.agentforge.model.chat.response.TokenUsage;
import cloud.changlu.agentforge.service.protocol.StreamEventResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 上下文用量中间件：每轮 LLM 调用完成后推送一条 {@code context/usage} 事件。
 *
 * <ul>
 *   <li>{@code tokens}：从 Agent memory（本轮 {@link ChatRequest#messages()} 快照）增量估算的上下文大小；
 *   <li>{@code cacheUsedPercent}：整个会话累计的缓存命中率 {@code ΣcachedTokens / ΣinputTokens}。
 * </ul>
 *
 * <p>观测旁路：任何异常只记日志，不影响 Agent 主流程。
 */
public class ContextUsageMiddleware implements IStreamingIAgentMiddleware {

    private static final Logger log = LoggerFactory.getLogger(ContextUsageMiddleware.class);
    private static final String EXT_CONTEXT_TOKENS = "agentforge.context.tokens";

    private final ServiceStreamingMiddleware streamingMiddleware;
    private final SessionLifecycleMiddleware lifecycleMiddleware;
    private final ContextTokenEstimator tokenEstimator;

    /** 当前模型的上下文上限（token）；&lt;=0 表示未知，前端只展示用量不展示占比。 */
    private final int maxContextTokens;

    /** memoryId -> 会话级缓存统计（跨多轮、跨多次提问累计）。 */
    private final Map<Object, SessionCacheStats> cacheStats =
            new ConcurrentHashMap<Object, SessionCacheStats>();

    public ContextUsageMiddleware(
            ServiceStreamingMiddleware streamingMiddleware,
            SessionLifecycleMiddleware lifecycleMiddleware,
            ContextTokenEstimator tokenEstimator) {
        this(streamingMiddleware, lifecycleMiddleware, tokenEstimator, 0);
    }

    public ContextUsageMiddleware(
            ServiceStreamingMiddleware streamingMiddleware,
            SessionLifecycleMiddleware lifecycleMiddleware,
            ContextTokenEstimator tokenEstimator,
            int maxContextTokens) {
        this.streamingMiddleware = streamingMiddleware;
        this.lifecycleMiddleware = lifecycleMiddleware;
        this.tokenEstimator = tokenEstimator;
        this.maxContextTokens = maxContextTokens;
    }

    @Override
    public ChatRequest beforeModelCall(
            int currentStep, ChatRequest request, AgentChatContext context) {
        try {
            if (context != null && request != null) {
                // 本轮发给模型的 memory 快照，按增量方式估算上下文 token。
                int tokens = tokenEstimator.estimate(context.getMemoryId(), request.messages());
                context.putExtension(EXT_CONTEXT_TOKENS, tokens);
            }
        } catch (RuntimeException e) {
            log.warn("estimate context tokens failed, step={}", currentStep, e);
        }
        return request;
    }

    @Override
    public ChatResponse afterModelCall(
            int currentStep,
            ChatRequest request,
            ChatResponse response,
            AgentChatContext context) {
        try {
            if (context == null || response == null) {
                return response;
            }
            TokenUsage usage = response.tokenUsage();
            if (usage == null) {
                return response;
            }
            Object memoryId = context.getMemoryId();

            // 会话级累计缓存命中率：Σcached / Σinput。
            SessionCacheStats stats =
                    cacheStats.computeIfAbsent(memoryId, key -> new SessionCacheStats());
            long totalInput;
            long totalCached;
            synchronized (stats) {
                stats.inputTokens += usage.inputTokens();
                stats.cachedTokens += usage.cachedTokens();
                totalInput = stats.inputTokens;
                totalCached = stats.cachedTokens;
            }
            int percent = totalInput > 0 ? (int) Math.round(totalCached * 100.0 / totalInput) : 0;

            Object pending = context.getExtension(EXT_CONTEXT_TOKENS);
            long tokens = pending instanceof Number ? ((Number) pending).longValue() : 0L;
            context.getExtensions().remove(EXT_CONTEXT_TOKENS);

            Map<String, Object> content = new LinkedHashMap<String, Object>();
            content.put("tokens", tokens);
            content.put("maxContextTokens", maxContextTokens);
            content.put("contextUsedPercent", percentOf(tokens, maxContextTokens));
            content.put("cacheUsedPercent", percent);
            content.put("cachedTokens", totalCached);
            content.put("inputTokens", totalInput);
            content.put("roundCachedTokens", usage.cachedTokens());
            content.put("roundInputTokens", usage.inputTokens());
            content.put("outputTokens", usage.outputTokens());
            content.put("totalTokens", usage.totalTokens());
            content.put("step", currentStep);
            content.put("questionRound", resolveRound(context));

            StreamEventResponse event = AgentContextUsageProcessor.usage(content);
            streamingMiddleware.publish(memoryId, event);
            lifecycleMiddleware.collectEvent(memoryId, event);
        } catch (RuntimeException e) {
            log.warn("push context usage failed, step={}", currentStep, e);
        }
        return response;
    }

    /** 会话删除时清理累计状态，避免内存常驻。 */
    public void evictSession(Object memoryId) {
        cacheStats.remove(memoryId);
        tokenEstimator.evict(memoryId);
    }

    /** 上下文占用百分比；上限未知时返回 -1，前端据此只展示用量。 */
    private static int percentOf(long tokens, int maxContextTokens) {
        if (maxContextTokens <= 0) {
            return -1;
        }
        int percent = (int) Math.round(tokens * 100.0 / maxContextTokens);
        return Math.max(0, Math.min(100, percent));
    }

    private int resolveRound(AgentChatContext context) {
        Object value = context.getExtension(DesktopTraceMiddleware.EXT_QUESTION_ROUND);
        return value instanceof Number ? ((Number) value).intValue() : 0;
    }

    private static final class SessionCacheStats {
        private long inputTokens;
        private long cachedTokens;
    }
}
