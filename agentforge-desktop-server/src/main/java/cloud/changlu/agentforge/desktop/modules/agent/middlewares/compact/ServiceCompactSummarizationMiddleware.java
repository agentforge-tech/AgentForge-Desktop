package cloud.changlu.agentforge.desktop.modules.agent.middlewares.compact;

import cloud.changlu.agentforge.agent.domain.pojo.AgentChatContext;
import cloud.changlu.agentforge.agent.extend.middlewares.compact.CompactSummarizationMiddleware;
import cloud.changlu.agentforge.agent.extend.middlewares.compact.domain.CompactEvent;
import cloud.changlu.agentforge.agent.extend.middlewares.compact.domain.CompactTrigger;
import cloud.changlu.agentforge.desktop.modules.chat.middleware.ServiceStreamingMiddleware;
import cloud.changlu.agentforge.desktop.modules.chat.middleware.SessionLifecycleMiddleware;
import cloud.changlu.agentforge.service.protocol.CompactResult;
import cloud.changlu.agentforge.service.protocol.StreamEventResponse;
import cloud.changlu.agentforge.service.protocol.processor.compact.AiCompactProcessor;

/**
 * 桌面端上下文压缩中间件：在 Core 压缩生命周期之上适配 SSE 事件。
 *
 * <p>压缩逻辑本身完全复用 {@link CompactSummarizationMiddleware}，这里只负责把「压缩开始 / 压缩结束」两个钩子
 * 归一成 {@link CompactResult} 并推送事件，使工作台能展示压缩状态与耗时。
 *
 * <p>发布粒度：{@link #publish(AgentChatContext, CompactResult)} 只接收压缩结果对象，事件如何组装（SSE 事件、
 * 类型、标题）由 {@link AiCompactProcessor} 决定；子类如需改投递渠道（例如只做指标上报）覆盖该方法即可，
 * 不必关心协议细节。
 */
public class ServiceCompactSummarizationMiddleware extends CompactSummarizationMiddleware {

    private final ServiceStreamingMiddleware streamingMiddleware;
    private final SessionLifecycleMiddleware sessionLifecycleMiddleware;

    /**
     * 是否输出完整压缩指标（环节、触发来源、前后消息与 Token、耗时等）。
     *
     * <p>桌面端前后台共用同一份事件：调试模式与发布模式的展示差异在前端收敛，因此默认输出完整指标，
     * 前端按当前渲染模式决定展示多少。
     */
    private final boolean detailed;

    public ServiceCompactSummarizationMiddleware(
            CompactConfig config, ServiceStreamingMiddleware streamingMiddleware) {
        this(config, streamingMiddleware, null, true);
    }

    public ServiceCompactSummarizationMiddleware(
            CompactConfig config,
            ServiceStreamingMiddleware streamingMiddleware,
            SessionLifecycleMiddleware sessionLifecycleMiddleware) {
        this(config, streamingMiddleware, sessionLifecycleMiddleware, true);
    }

    public ServiceCompactSummarizationMiddleware(
            CompactConfig config,
            ServiceStreamingMiddleware streamingMiddleware,
            SessionLifecycleMiddleware sessionLifecycleMiddleware,
            boolean detailed) {
        super(config);
        if (streamingMiddleware == null) {
            throw new IllegalArgumentException("streamingMiddleware must not be null");
        }
        this.streamingMiddleware = streamingMiddleware;
        this.sessionLifecycleMiddleware = sessionLifecycleMiddleware;
        this.detailed = detailed;
    }

    @Override
    public void beforeCompact(
            int currentStep,
            CompactTrigger trigger,
            int beforeMessages,
            int beforeTokens,
            int maxContextTokens,
            AgentChatContext chatContext) {
        CompactResult result = new CompactResult();
        result.setStatus(STATUS_COMPACTING);
        result.setTrigger(trigger == null ? null : trigger.getCode());
        if (detailed) {
            result.setCurrentStep(currentStep);
            result.setBeforeMessages(beforeMessages);
            result.setBeforeTokens(beforeTokens);
            result.setMaxContextTokens(maxContextTokens);
            result.setBeforeUsagePercent(usagePercent(beforeTokens, maxContextTokens));
            result.setTriggerDescription(trigger == null ? null : trigger.getDescription());
        }
        publish(chatContext, result);
    }

    @Override
    public void afterCompact(CompactEvent event, AgentChatContext chatContext) {
        if (event == null) {
            return;
        }
        CompactResult result = new CompactResult();
        result.setStatus(event.isSuccess() ? STATUS_COMPACTED : STATUS_COMPACT_FAILED);
        result.setSuccess(event.isSuccess());
        result.setDuration(event.getDurationMs());
        result.setTrigger(event.getTrigger() == null ? null : event.getTrigger().getCode());
        if (detailed) {
            result.setCurrentStep(event.getStep());
            result.setBeforeMessages(event.getBeforeMessages());
            result.setAfterMessages(event.getAfterMessages());
            result.setBeforeTokens(event.getBeforeTokens());
            result.setAfterTokens(event.getAfterTokens());
            result.setMaxContextTokens(event.getMaxContextTokens());
            result.setBeforeUsagePercent(
                    usagePercent(event.getBeforeTokens(), event.getMaxContextTokens()));
            result.setAfterUsagePercent(
                    usagePercent(event.getAfterTokens(), event.getMaxContextTokens()));
            result.setSavedTokens(event.getBeforeTokens() - event.getAfterTokens());
            result.setSavedPercent(
                    event.getBeforeTokens() <= 0
                            ? 0D
                            : (double) (event.getBeforeTokens() - event.getAfterTokens())
                                    / event.getBeforeTokens()
                                    * 100D);
            result.setTriggerDescription(
                    event.getTrigger() == null ? null : event.getTrigger().getDescription());
        }
        if (!event.isSuccess()) {
            result.setErrorMessage(event.getErrorMessage());
        }
        publish(chatContext, result);
    }

    /**
     * 压缩状态发布入口：只暴露压缩结果，不暴露协议。
     *
     * <p>默认实现把结果转成 SSE 事件推给当前会话，并计入会话生命周期事件快照（保证历史会话重放能还原压缩记录）。
     */
    protected void publish(AgentChatContext context, CompactResult result) {
        Object memoryId = context == null ? null : context.getMemoryId();
        StreamEventResponse event = toEvent(result);
        streamingMiddleware.publish(memoryId, event);
        if (sessionLifecycleMiddleware != null) {
            sessionLifecycleMiddleware.collectEvent(memoryId, event);
        }
    }

    /** 按压缩状态选择事件类型：开始 / 完成 / 失败。 */
    private static StreamEventResponse toEvent(CompactResult result) {
        if (result == null) {
            return null;
        }
        String status = result.getStatus();
        if (STATUS_COMPACTED.equals(status)) {
            return AiCompactProcessor.compacted(result);
        }
        if (STATUS_COMPACT_FAILED.equals(status)) {
            return AiCompactProcessor.failed(result);
        }
        return AiCompactProcessor.compacting(result);
    }

    private static Double usagePercent(int tokens, int maxContextTokens) {
        return maxContextTokens <= 0 ? null : (double) tokens / maxContextTokens * 100D;
    }

    private static final String STATUS_COMPACTING = "compacting";
    private static final String STATUS_COMPACTED = "compacted";
    private static final String STATUS_COMPACT_FAILED = "compact_failed";
}
