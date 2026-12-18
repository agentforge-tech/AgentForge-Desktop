package cloud.changlu.agentforge.desktop.modules.chat.middleware;

import cloud.changlu.agentforge.agent.component.governance.interrupt.domain.AgentSuspendInfo;
import cloud.changlu.agentforge.agent.component.memory.ChatMemory;
import cloud.changlu.agentforge.agent.component.memory.store.ChatMessageCodec;
import cloud.changlu.agentforge.agent.component.middleware.IAgentMiddleware;
import cloud.changlu.agentforge.agent.domain.pojo.AgentChatContext;
import cloud.changlu.agentforge.agent.domain.vo.StopResult;
import cloud.changlu.agentforge.desktop.modules.chat.dao.AgentExecutionMemoryMapper;
import cloud.changlu.agentforge.desktop.modules.chat.domain.AgentExecutionMemoryPojo;
import cloud.changlu.agentforge.model.chat.message.ChatMessage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 执行维度记忆快照中间件。
 *
 * <p>每次执行收口时，把本次执行最终的 {@code ChatMessage} 列表旁路写入 {@code ai_agent_execution_memory}，使「历史上某次对话那一刻的
 * Agent 记忆」可被独立读取与克隆。
 *
 * <p>能力边界（重要）：本中间件只<b>读取</b> {@code chatContext.getChatMemory()} 并落库， <b>不改变</b>本次执行读写的
 * memoryId。会话即时记忆仍由 {@code ai_agent_memory} 维护， 本表是追加的事实记录，两者每次收口后内容一致，但只有本表保留历史。
 *
 * <p>容错要求：任何异常都只记日志，绝不能影响主流程收口；快照缺失属于可降级问题， 分支侧会回退到轮次推断并标记 {@code degradedMemory}。
 */
public class ExecutionMemorySnapshotMiddleware implements IAgentMiddleware {

    private static final Logger log =
            LoggerFactory.getLogger(ExecutionMemorySnapshotMiddleware.class);
    private static final DateTimeFormatter FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public static final String STATE_COMPLETED = "COMPLETED";
    public static final String STATE_FAILED = "FAILED";
    public static final String STATE_INTERRUPTED = "INTERRUPTED";

    private final AgentExecutionMemoryMapper mapper;
    private final ChatMessageCodec codec = new ChatMessageCodec();

    public ExecutionMemorySnapshotMiddleware(AgentExecutionMemoryMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public void onStop(int currentStep, StopResult stopResult, AgentChatContext chatContext) {
        persist(chatContext, STATE_COMPLETED);
    }

    @Override
    public void onStopWithError(int currentStep, Throwable error, AgentChatContext chatContext) {
        persist(chatContext, STATE_FAILED);
    }

    /** HITL 中断也要落一份：否则恢复后的记忆没有执行归属，分支时会出现断层。 */
    @Override
    public void onInterruptRequested(
            int currentStep, AgentSuspendInfo suspendInfo, AgentChatContext chatContext) {
        persist(chatContext, STATE_INTERRUPTED);
    }

    private void persist(AgentChatContext chatContext, String state) {
        if (chatContext == null) {
            return;
        }
        try {
            Object memoryId = chatContext.getMemoryId();
            String executionId = chatContext.getExecutionId();
            if (memoryId == null || executionId == null) {
                // 缺少必要标识时直接跳过，不能凭猜测写一条归错属的记录。
                return;
            }
            ChatMemory memory = chatContext.getChatMemory();
            List<ChatMessage> messages = memory == null ? null : memory.messages();
            if (messages == null || messages.isEmpty()) {
                return;
            }

            AgentExecutionMemoryPojo pojo = new AgentExecutionMemoryPojo();
            pojo.setMemoryId(String.valueOf(memoryId));
            pojo.setExecutionId(executionId);
            pojo.setAiMessageId(
                    asLong(chatContext.getExtension(SessionLifecycleMiddleware.EXT_AI_MESSAGE_ID)));
            pojo.setBoundarySeqNum(
                    asInt(chatContext.getExtension(SessionLifecycleMiddleware.EXT_SEQ_NUM)));
            pojo.setState(state);
            pojo.setMessageCount(messages.size());
            pojo.setContent(codec.encodeAll(messages));
            pojo.setCreateTime(LocalDateTime.now().format(FORMATTER));

            mapper.upsert(pojo);
            log.info(
                    "execution memory snapshot saved, memoryId={}, executionId={}, state={}, size={}",
                    pojo.getMemoryId(),
                    executionId,
                    state,
                    pojo.getMessageCount());
        } catch (RuntimeException e) {
            // 快照失败不能影响主流程收口：分支侧存在降级路径。
            log.warn("failed to persist execution memory snapshot, state={}", state, e);
        }
    }

    private static Long asLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return Long.valueOf(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Integer asInt(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        try {
            return Integer.valueOf(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
