package cloud.changlu.agentforge.desktop.modules.chat.middleware;

import cloud.changlu.agentforge.agent.component.governance.interrupt.domain.AgentInterruptSnapshot;
import cloud.changlu.agentforge.agent.component.governance.interrupt.domain.InterruptResumeContext;
import cloud.changlu.agentforge.desktop.modules.chat.context.DesktopAgentContextAccessor;
import cloud.changlu.agentforge.desktop.modules.chat.context.DesktopExecutionContext;
import cloud.changlu.agentforge.desktop.modules.chat.service.MessageEventSnapshotService;
import cloud.changlu.agentforge.desktop.modules.model.service.ModelCallDiagnostics;

import cloud.changlu.agentforge.agent.component.middleware.IStreamingIAgentMiddleware;
import cloud.changlu.agentforge.agent.domain.pojo.AgentChatContext;
import cloud.changlu.agentforge.agent.domain.vo.StopResult;
import cloud.changlu.agentforge.agent.stream.PartialThinking;
import cloud.changlu.agentforge.model.chat.message.ToolExecutionRequest;
import cloud.changlu.agentforge.desktop.modules.session.dao.AgentSessionMapper;
import cloud.changlu.agentforge.desktop.modules.session.dao.AgentSessionMessageMapper;
import cloud.changlu.agentforge.desktop.modules.session.enums.SessionMessageStatusEnum;
import cloud.changlu.agentforge.desktop.modules.session.enums.SessionStatusEnum;
import cloud.changlu.agentforge.desktop.modules.session.enums.SessionStatusTransfer;
import cloud.changlu.agentforge.service.protocol.StreamEventResponse;
import cloud.changlu.agentforge.service.protocol.ToolCallResult;
import cloud.changlu.agentforge.service.protocol.processor.AiResponseProcessor;
import cloud.changlu.agentforge.service.protocol.processor.think.AiThinkProcessor;
import cloud.changlu.agentforge.service.protocol.processor.tool.AiToolCallProcessor;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 会话生命周期中间件：唯一负责 AI 消息创建后的状态推进、事件收集与一次性收口。
 *
 * <p>会话与 USER/AI 占位消息在请求初始化阶段完成；这里的职责边界是：
 *
 * <ul>
 *   <li>{@code onInitComplete}：AI 消息 1 → 2，写 started_at，会话 0/2/3 → 1
 *   <li>流式期间：事件只在内存聚合，不写库
 *   <li>{@code onStop}/{@code onStopWithError}：一次性写 content/events/elapsed_ms/终态，会话回 2
 * </ul>
 */
public class SessionLifecycleMiddleware implements IStreamingIAgentMiddleware {

    private static final Logger log = LoggerFactory.getLogger(SessionLifecycleMiddleware.class);

    /** 会话会话标识（等于 memoryId），由请求初始化写入运行期上下文。 */
    public static final String EXT_SESSION_ID = "session.sessionId";

    /** AI 消息主键。 */
    public static final String EXT_AI_MESSAGE_ID = "session.aiMessageId";

    /** 本轮 AI 消息顺序号。 */
    public static final String EXT_SEQ_NUM = "session.seqNum";

    private final AgentSessionMapper agentSessionMapper;
    private final AgentSessionMessageMapper agentSessionMessageMapper;
    private final DesktopAgentContextAccessor contextAccessor = new DesktopAgentContextAccessor();
    private final MessageEventSnapshotService snapshots;
    private final ObjectMapper objectMapper;

    private final Map<Object, RunState> states = new ConcurrentHashMap<>();

    public SessionLifecycleMiddleware(
            AgentSessionMapper agentSessionMapper,
            AgentSessionMessageMapper agentSessionMessageMapper,
            MessageEventSnapshotService snapshots,
            ObjectMapper objectMapper) {
        this.agentSessionMapper = agentSessionMapper;
        this.agentSessionMessageMapper = agentSessionMessageMapper;
        this.snapshots = snapshots;
        this.objectMapper = objectMapper;
    }

    /** 二段式任务在线程池启动前预注册状态，保证线程池拒绝也能收口占位消息。 */
    public void registerRun(
            Object memoryId, String sessionId, Long sessionPk, Long aiMessageId) {
        if (memoryId == null || aiMessageId == null) {
            return;
        }
        states.compute(memoryId, (key, existing) ->
                existing != null && aiMessageId.equals(existing.aiMessageId)
                        ? existing : new RunState(key, sessionId, sessionPk, aiMessageId));
    }

    // Framework 为下一轮创建新请求。只在同一消息、同一来源执行上交接已验证的归属字段。
    @Override
    public void onAfterInterruptResume(InterruptResumeContext resume, AgentChatContext context) {
        AgentInterruptSnapshot snapshot = resume.getSnapshot();
        RunState state = states.get(context.getMemoryId());
        if (state == null) return;
        DesktopExecutionContext owner = contextAccessor.requireForHitl(snapshot);
        if (!state.aiMessageId.equals(owner.getAiMessageId())
                || !state.sessionId.equals(owner.getSessionId())
                || !java.util.Objects.equals(state.sessionPk, owner.getSessionPk())
                || !state.memoryId.equals(snapshot.getMemoryId())
                || !context.getExecutionId().equals(snapshot.getSourceExecutionId())) {
            throw new IllegalStateException("HITL_RESUME_OWNER_MISMATCH: " + snapshot.getBatchId());
        }
        state.resumeOwner = owner;
        state.resumeSource = snapshot.getSourceExecutionId();
    }

    @Override
    public void onInitComplete(AgentChatContext chatContext) {
        RunState state = state(chatContext);
        if (state == null) {
            return;
        }
        String source = state.resumeSource;
        if (source != null && Boolean.TRUE.equals(chatContext.getExtension("agentforge.resume"))
                && source.equals(chatContext.getExtension("agentforge.previousExecutionId"))) {
            contextAccessor.write(chatContext.getExtensions(), state.resumeOwner);
            state.resumeSource = null;
            state.resumeOwner = null;
            log.info("审批恢复上下文已加载, memoryId={}, messageId={}, sourceExecutionId={}, executionId={}",
                    state.memoryId, state.aiMessageId, source, chatContext.getExecutionId());
        } else if (source != null) {
            log.warn("跳过不匹配的审批恢复上下文, memoryId={}, messageId={}, expectedSource={}, actualSource={}",
                    state.memoryId, state.aiMessageId, source,
                    chatContext.getExtension("agentforge.previousExecutionId"));
        }
        state.executionId = chatContext.getExecutionId();
        String now = nowString();
        safeRun(
                "mark running",
                () -> {
                    agentSessionMessageMapper.updateStarted(
                            state.aiMessageId,
                            SessionMessageStatusEnum.RUNNING.getCode(),
                            now,
                            chatContext.getExecutionId(),
                            now);
                    agentSessionMapper.updateStatusBySessionId(
                            state.sessionId, SessionStatusEnum.RUNNING.getCode(), now);
                });
    }

    @Override
    public void onPartialThinking(
            int currentStep, PartialThinking partialThinking, AgentChatContext chatContext) {
        RunState state = state(chatContext);
        if (state == null || partialThinking == null || partialThinking.text() == null) {
            return;
        }
        state.collect(AiThinkProcessor.respThink(partialThinking.text(), false));
    }

    @Override
    public void onPartialResponse(
            int currentStep, String partialResponse, AgentChatContext chatContext) {
        RunState state = state(chatContext);
        if (state == null || partialResponse == null) {
            return;
        }
        state.content.append(partialResponse);
        state.collect(AiResponseProcessor.respText(partialResponse, false));
    }

    @Override
    public void beforeToolExecution(
            ToolExecutionRequest toolRequest, AgentChatContext chatContext) {
        RunState state = state(chatContext);
        if (state == null || toolRequest == null) {
            return;
        }
        state.toolStarted(toolRequest);
        ToolCallResult card = new ToolCallResult();
        card.setToolCallId(toolRequest.id());
        card.setToolName(toolRequest.name());
        card.setInputParams(toolRequest.arguments());
        card.setDescription("Tool execution in progress");
        state.collect(AiToolCallProcessor.toolCallCard(card, false));
    }

    @Override
    public String afterToolExecution(
            ToolExecutionRequest toolRequest, String toolResult, AgentChatContext chatContext) {
        RunState state = state(chatContext);
        if (state != null) {
            state.collectTool(toolRequest, toolResult, false);
        }
        return toolResult;
    }

    @Override
    public void onToolExecutionError(
            ToolExecutionRequest toolRequest, Throwable error, AgentChatContext chatContext) {
        RunState state = state(chatContext);
        if (state != null) {
            state.collectTool(toolRequest, message(error), true);
        }
    }

    @Override
    public void beforeConcurrentToolExecution(
            List<ToolExecutionRequest> toolRequests, AgentChatContext chatContext) {
        RunState state = state(chatContext);
        if (state == null || toolRequests == null) {
            return;
        }
        for (ToolExecutionRequest toolRequest : toolRequests) {
            state.toolStarted(toolRequest);
            ToolCallResult card = new ToolCallResult();
            card.setToolCallId(toolRequest.id());
            card.setToolName(toolRequest.name());
            card.setInputParams(toolRequest.arguments());
            card.setDescription("Tool execution in progress");
            state.collect(AiToolCallProcessor.toolCallCard(card, false));
        }
    }

    @Override
    public void onConcurrentToolExecutionComplete(
            ToolExecutionRequest toolRequest,
            String toolResult,
            Throwable error,
            AgentChatContext chatContext) {
        if (error != null) {
            return;
        }
        RunState state = state(chatContext);
        if (state != null && toolRequest != null) {
            state.collectTool(toolRequest, toolResult, false);
        }
    }

    @Override
    public void onStop(int currentStep, StopResult stopResult, AgentChatContext chatContext) {
        SessionMessageStatusEnum status =
                SessionStatusTransfer.fromStopResult(
                        stopResult == null ? null : stopResult.getStopResultState());
        String fallback = null;
        if (stopResult != null) {
            fallback =
                    stopResult.getResult() != null
                            ? stopResult.getResult()
                            : stopResult.getReason();
        }
        finish(chatContext, status, fallback);
    }

    @Override
    public void onStopWithError(int currentStep, Throwable error, AgentChatContext chatContext) {
        finish(chatContext, SessionMessageStatusEnum.FAILED, message(error));
    }

    /** 收集由其他业务中间件产生的事件，使实时流与历史重放使用同一份协议。 */
    public void collectEvent(Object memoryId, StreamEventResponse event) {
        RunState state = memoryId == null ? null : states.get(memoryId);
        if (state != null && event != null) {
            state.collect(event);
        }
    }

    /** HITL 挂起不收口 RunState，仅刷新事件并把会话置为等待人工处理。 */
    public void markWaitingForHitl(Object memoryId, StreamEventResponse event) {
        RunState state = memoryId == null ? null : states.get(memoryId);
        if (state == null) {
            return;
        }
        if (event != null) {
            state.collect(event);
        }
        String now = nowString();
        String eventsJson = snapshotFor(state);
        safeRun(
                "mark waiting hitl",
                () -> {
                    agentSessionMessageMapper.updateSnapshot(
                            state.aiMessageId,
                            SessionMessageStatusEnum.WAITING_HITL.getCode(),
                            eventsJson,
                            now);
                    agentSessionMapper.updateStatusBySessionId(
                            state.sessionId, SessionStatusEnum.WAITING_HITL.getCode(), now);
                });
    }

    /** 恢复原 RunState，不创建新的 AI 消息。 */
    public void markResuming(Object memoryId, StreamEventResponse event) {
        RunState state = memoryId == null ? null : states.get(memoryId);
        if (state == null) {
            return;
        }
        if (event != null) {
            state.collect(event);
        }
        String now = nowString();
        safeRun(
                "mark resuming hitl",
                () -> {
                    agentSessionMessageMapper.updateSnapshot(
                            state.aiMessageId, SessionMessageStatusEnum.RUNNING.getCode(),
                            snapshotFor(state), now);
                    agentSessionMapper.updateStatusBySessionId(
                            state.sessionId, SessionStatusEnum.RUNNING.getCode(), now);
                });
    }

    /** 等待 HITL 时用户主动停止，直接收口原 AI 消息。 */
    public void cancelWaitingForHitl(Object memoryId, StreamEventResponse event) {
        RunState state = memoryId == null ? null : states.get(memoryId);
        if (state == null) {
            return;
        }
        if (event != null) {
            state.collect(event);
        }
        finishState(state, SessionMessageStatusEnum.CANCELLED, "用户取消了等待中的人工交互");
    }

    /** 异常兜底：Controller 启动失败时也能收口。 */
    public void finishWithError(Object memoryId, Throwable error) {
        RunState state = memoryId == null ? null : states.get(memoryId);
        if (state == null) {
            return;
        }
        finishState(state, SessionMessageStatusEnum.FAILED, message(error));
    }

    public boolean ownsExecution(AgentChatContext context) {
        if (context == null || context.getMemoryId() == null || context.getExecutionId() == null) return false;
        RunState state = states.get(context.getMemoryId());
        return state != null && context.getExecutionId().equals(state.executionId) && !state.finished.get();
    }

    private void finish(
            AgentChatContext chatContext, SessionMessageStatusEnum status, String fallbackContent) {
        RunState state = state(chatContext);
        if (state == null) {
            return;
        }
        finishState(state, status, fallbackContent);
    }

    private void finishState(
            RunState state, SessionMessageStatusEnum status, String fallbackContent) {
        if (state == null || !state.finished.compareAndSet(false, true)) {
            return;
        }
        long finishedMillis = System.currentTimeMillis();
        String finishedAt = formatTime(finishedMillis);
        String content =
                state.content.length() > 0
                        ? state.content.toString()
                        : (fallbackContent == null ? state.content.toString() : fallbackContent);
        long elapsed = Math.max(0L, finishedMillis - state.startedAt);
        String eventsJson = snapshotFor(state);
        try {
            agentSessionMessageMapper.finish(
                    state.aiMessageId,
                    status.getCode(),
                    content,
                    eventsJson,
                    elapsed,
                    finishedAt,
                    finishedAt);
            agentSessionMapper.updateStatus(
                    state.sessionPk, SessionStatusEnum.FINISHED.getCode(), finishedAt);
        } catch (RuntimeException e) {
            log.warn(
                    "会话收口写入失败, sessionId={}, aiMessageId={}",
                    state.sessionId,
                    state.aiMessageId,
                    e);
        } finally {
            states.remove(state.memoryId, state);
        }
    }

    private static String nowString() {
        return formatTime(System.currentTimeMillis());
    }

    private static String formatTime(long millis) {
        return java.time.LocalDateTime.ofInstant(
                        java.time.Instant.ofEpochMilli(millis), java.time.ZoneId.systemDefault())
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
    }

    private String snapshotFor(RunState state) {
        try {
            String json = snapshots.buildSnapshot(state.aiMessageId);
            if (json != null) return json;
        } catch (RuntimeException e) {
            log.warn("读取事件快照失败，使用本轮内存记录, messageId={}", state.aiMessageId, e);
        }
        return toJson(state.events);
    }

    private String toJson(List<StreamEventResponse> events) {
        if (events == null || events.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(events);
        } catch (Exception e) {
            log.warn("会话事件序列化失败, size={}", events.size(), e);
            return null;
        }
    }

    private RunState state(AgentChatContext chatContext) {
        if (chatContext == null) {
            return null;
        }
        Object memoryId = chatContext.getMemoryId();
        if (memoryId == null) {
            return null;
        }
        RunState existing = states.get(memoryId);
        if (existing != null) {
            return existing;
        }
        Object sessionId = chatContext.getExtension(EXT_SESSION_ID);
        Object aiMessageId = chatContext.getExtension(EXT_AI_MESSAGE_ID);
        if (sessionId == null || aiMessageId == null) {
            return null;
        }
        RunState created =
                new RunState(
                        memoryId,
                        String.valueOf(sessionId),
                        toLong(chatContext.getExtension("session.sessionPk")),
                        toLong(aiMessageId));
        RunState previous = states.putIfAbsent(memoryId, created);
        return previous == null ? created : previous;
    }

    private static Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return Long.valueOf(String.valueOf(value));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String message(Throwable error) {
        return ModelCallDiagnostics.message(error);
    }

    private static void safeRun(String action, Runnable runnable) {
        try {
            runnable.run();
        } catch (RuntimeException e) {
            log.warn("会话中间件执行失败: {}", action, e);
        }
    }

    /** 单次运行状态。 */
    private static final class RunState {
        private final Object memoryId;
        private final String sessionId;
        private final Long sessionPk;
        private final Long aiMessageId;
        private volatile String executionId;
        private volatile String resumeSource;
        private DesktopExecutionContext resumeOwner;
        private final long startedAt = System.currentTimeMillis();
        private final StringBuilder content = new StringBuilder();
        private final List<StreamEventResponse> events = new ArrayList<>();
        private final Map<String, Long> toolStartTimes = new ConcurrentHashMap<>();
        private final java.util.concurrent.atomic.AtomicBoolean finished =
                new java.util.concurrent.atomic.AtomicBoolean(false);

        private RunState(Object memoryId, String sessionId, Long sessionPk, Long aiMessageId) {
            this.memoryId = memoryId;
            this.sessionId = sessionId;
            this.sessionPk = sessionPk;
            this.aiMessageId = aiMessageId;
        }

        private synchronized void collect(StreamEventResponse event) {
            if (event != null) {
                events.add(event);
            }
        }

        private void toolStarted(ToolExecutionRequest request) {
            if (request.id() != null) {
                toolStartTimes.put(request.id(), System.currentTimeMillis());
            }
        }

        private void collectTool(ToolExecutionRequest request, String result, boolean failed) {
            long duration = 0L;
            if (request != null && request.id() != null) {
                Long start = toolStartTimes.remove(request.id());
                if (start != null) {
                    duration = System.currentTimeMillis() - start;
                }
            }
            ToolCallResult card = new ToolCallResult();
            if (request != null) {
                card.setToolCallId(request.id());
                card.setToolName(request.name());
                card.setInputParams(request.arguments());
            }
            card.setDescription(failed ? "Tool execution failed" : "Tool execution completed");
            card.setOutputResult(result);
            card.setDuration(duration);
            collect(AiToolCallProcessor.toolCallCard(card, true));
        }
    }
}
