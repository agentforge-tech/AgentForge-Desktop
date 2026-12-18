package cloud.changlu.agentforge.desktop.modules.schedule.service;

import cloud.changlu.agentforge.desktop.modules.chat.domain.ChatStreamRequest;
import cloud.changlu.agentforge.desktop.modules.chat.domain.ChatTaskSubmitVo;
import cloud.changlu.agentforge.desktop.modules.chat.governance.DesktopPermissionMode;
import cloud.changlu.agentforge.desktop.modules.chat.service.ChatTaskService;
import cloud.changlu.agentforge.desktop.modules.session.dao.AgentSessionMessageMapper;
import cloud.changlu.agentforge.desktop.modules.session.domain.AgentSessionMessagePojo;
import cloud.changlu.agentforge.desktop.modules.session.enums.SessionMessageStatusEnum;
import cloud.changlu.agentforge.desktop.modules.session.enums.SessionStatusTransfer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

/**
 * 定时任务的「阻塞式」Agent 执行器。
 *
 * <p>{@link ChatTaskService#submit} 把执行丢到线程池后立即返回 {@code messageId}，而调度模块以 {@code
 * ScheduleJobRunner.run} 的同步返回值判定实例成败。因此这里提交后轮询 AI 消息状态直到终态， 再取最终内容作为运行结果返回。
 *
 * <p>定时任务无人值守，统一使用 headless 运行（BYPASS + 不启用 ask_user），并对同一任务加串行锁， 保证复用同一 sessionId 时不并发执行。
 */
@Service
public class ScheduledAgentRunService {

    private static final Logger log = LoggerFactory.getLogger(ScheduledAgentRunService.class);

    private final ChatTaskService chatTaskService;
    private final AgentSessionMessageMapper messageMapper;

    /** 轮询 AI 消息状态的间隔（毫秒）。默认 1000ms = 1 秒；最小 200ms，防止高频查库。 */
    private final long pollIntervalMs;

    /** 单次定时执行的最长等待时间（毫秒）。默认 1800000ms = 30 分钟；至少为轮询间隔的 2 倍。 */
    private final long timeoutMs;

    /** 任务级串行锁：同一任务复用同一会话时禁止并发执行。 */
    private final Map<Long, Object> taskLocks = new ConcurrentHashMap<Long, Object>();

    /**
     * @param chatTaskService 二段式对话的提交/停止服务；定时运行用它提交任务，超时时主动停止
     * @param messageMapper AI 消息 Mapper；按 messageId 轮询消息状态，终态后读取 content 作为运行结果
     * @param pollIntervalMs 状态轮询间隔，默认 1000ms（1 秒），配置项 {@code
     *     agentforge.desktop.schedule.run-poll-interval-ms}； 运行时下限 200ms
     * @param timeoutMs 单次执行等待超时，默认 1800000ms（30 分钟），配置项 {@code
     *     agentforge.desktop.schedule.run-timeout-ms}；运行时下限为 {@code pollIntervalMs * 2}
     */
    public ScheduledAgentRunService(
            ChatTaskService chatTaskService,
            AgentSessionMessageMapper messageMapper,
            @Value("${agentforge.desktop.schedule.run-poll-interval-ms:1000}") long pollIntervalMs,
            @Value("${agentforge.desktop.schedule.run-timeout-ms:1800000}") long timeoutMs) {
        this.chatTaskService = chatTaskService;
        this.messageMapper = messageMapper;
        this.pollIntervalMs = Math.max(200L, pollIntervalMs);
        this.timeoutMs = Math.max(this.pollIntervalMs * 2, timeoutMs);
    }

    public RunOutcome runBlocking(
            Long taskId, String aid, String prompt, Long modelId, Long workspaceId) {
        Object lock = taskLocks.computeIfAbsent(taskId, key -> new Object());
        synchronized (lock) {
            ChatStreamRequest request = new ChatStreamRequest();
            request.setAid(aid);
            request.setMessage(prompt);
            request.setSessionId("sched-" + taskId);
            request.setMode(DesktopPermissionMode.BYPASS.getCode());
            request.setModelId(modelId);
            request.setWorkspaceId(workspaceId);
            request.setHeadless(Boolean.TRUE);
            ChatTaskSubmitVo submitted = chatTaskService.submit(request);
            return await(submitted.getMessageId(), submitted.getSessionId());
        }
    }

    private RunOutcome await(Long messageId, String sessionId) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (Thread.currentThread().isInterrupted()) {
                stopQuietly(messageId);
                return new RunOutcome(false, null, sessionId, "定时执行被中断");
            }
            AgentSessionMessagePojo message = messageMapper.selectById(messageId);
            SessionMessageStatusEnum status =
                    message == null
                            ? null
                            : SessionMessageStatusEnum.getByCode(message.getStatus());
            if (SessionStatusTransfer.isTerminal(status)) {
                boolean success = status == SessionMessageStatusEnum.SUCCEEDED;
                String content = message.getContent();
                if (!success && (content == null || content.trim().isEmpty())) {
                    content = "定时执行未成功，状态=" + (status == null ? "未知" : status.getDescription());
                }
                return new RunOutcome(success, content, sessionId, success ? null : content);
            }
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(pollIntervalMs));
        }
        stopQuietly(messageId);
        log.warn("定时任务执行超时, taskId session={}, messageId={}", sessionId, messageId);
        return new RunOutcome(false, null, sessionId, "定时执行超时");
    }

    private void stopQuietly(Long messageId) {
        try {
            chatTaskService.stop(messageId);
        } catch (RuntimeException e) {
            log.debug("停止超时定时任务失败, messageId={}, reason={}", messageId, e.getMessage());
        }
    }

    /** 定时运行结果。 */
    public static final class RunOutcome {
        private final boolean success;
        private final String content;
        private final String sessionId;
        private final String error;

        public RunOutcome(boolean success, String content, String sessionId, String error) {
            this.success = success;
            this.content = content;
            this.sessionId = sessionId;
            this.error = error;
        }

        public boolean isSuccess() {
            return success;
        }

        public String getContent() {
            return content;
        }

        public String getSessionId() {
            return sessionId;
        }

        public String getError() {
            return error;
        }
    }
}
