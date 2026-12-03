package cloud.changlu.agentforge.desktop.modules.session.service;

import cloud.changlu.agentforge.desktop.modules.session.domain.AgentSessionMessagePojo;
import cloud.changlu.agentforge.desktop.modules.session.enums.SessionMessageRoleEnum;
import cloud.changlu.agentforge.agent.component.memory.store.ChatMessageCodec;
import cloud.changlu.agentforge.desktop.modules.chat.dao.AgentExecutionMemoryMapper;
import cloud.changlu.agentforge.desktop.modules.chat.domain.AgentExecutionMemoryPojo;
import cloud.changlu.agentforge.desktop.store.SqliteChatMemoryStore;
import cloud.changlu.agentforge.model.chat.message.ChatMessage;
import cloud.changlu.agentforge.model.chat.message.ChatMessageType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 复制会话（分支）时的 Agent 记忆初始化。
 *
 * <p>只复制会话消息表不够：页面能显示历史，但 Agent 在分支里的第一次调用读的是
 * {@code ai_agent_memory}，若不初始化，模型看不到任何分支前的上下文。
 *
 * <p>映射策略（与设计文档一致）：数据库中的每条 USER 消息对应记忆里第 N 条
 * {@link ChatMessageType#USER} 消息；系统消息始终保留在头部，不参与轮次计数。
 * 选中 AI 消息时，保留到该轮 AI 段结束（含工具调用与工具结果），保证工具链上下文完整。
 */
@Service
public class SessionForkMemoryService {

    private static final Logger log = LoggerFactory.getLogger(SessionForkMemoryService.class);

    private final SqliteChatMemoryStore memoryStore;
    private final AgentExecutionMemoryMapper executionMemoryMapper;
    private final ChatMessageCodec codec = new ChatMessageCodec();

    public SessionForkMemoryService(
            SqliteChatMemoryStore memoryStore,
            AgentExecutionMemoryMapper executionMemoryMapper) {
        this.memoryStore = memoryStore;
        this.executionMemoryMapper = executionMemoryMapper;
    }

    /**
     * 分支记忆初始化的结果。
     *
     * <p>{@code degraded=true} 表示未命中执行记忆快照、回退到轮次推断，上下文可能不精确。
     */
    public static class ForkMemoryResult {
        private final int copiedMemorySize;
        private final String sourceExecutionId;
        private final boolean degraded;

        public ForkMemoryResult(int copiedMemorySize, String sourceExecutionId, boolean degraded) {
            this.copiedMemorySize = copiedMemorySize;
            this.sourceExecutionId = sourceExecutionId;
            this.degraded = degraded;
        }

        public int getCopiedMemorySize() { return copiedMemorySize; }
        public String getSourceExecutionId() { return sourceExecutionId; }
        public boolean isDegraded() { return degraded; }
    }

    /**
     * 从源会话记忆裁剪出分支记忆，并写入目标会话的 memory_id。
     *
     * <p>取记忆的优先级：
     * <ol>
     *   <li>优先按边界序号命中 {@code ai_agent_execution_memory} 的执行快照，精确切分；</li>
     *   <li>未命中时回退到会话当前记忆的轮次推断，并标记 {@code degraded}。</li>
     * </ol>
     *
     * @param boundarySeqNum 边界消息的 seq_num，用于定位覆盖它的那次执行
     * @param boundaryRole   边界消息角色码：1=USER，2=AI
     * @throws IllegalStateException 记忆解码或写入失败，由外层事务回滚
     */
    public ForkMemoryResult initializeFromMemory(
            String sourceSessionKey,
            String targetSessionKey,
            List<AgentSessionMessagePojo> copiedMessages,
            Integer boundarySeqNum,
            Integer boundaryRole) {
        SnapshotSlice slice = sliceFromExecutionSnapshot(sourceSessionKey, boundarySeqNum, boundaryRole);
        if (slice != null) {
            memoryStore.replaceMessagesStrict(targetSessionKey, slice.messages);
            log.info("fork memory from execution snapshot, sourceExecutionId={}, copiedMemorySize={}",
                    slice.executionId, slice.messages.size());
            return new ForkMemoryResult(slice.messages.size(), slice.executionId, false);
        }

        // 兜底：历史会话可能没有执行记忆记录（功能上线前的数据）。
        List<ChatMessage> sourceMemory = memoryStore.getMessagesStrict(sourceSessionKey);
        List<ChatMessage> trimmed = trim(sourceMemory, copiedMessages);
        if (trimmed.isEmpty()) {
            // 源侧本就没有记忆（例如历史消息来自更早版本），不写入空记录，
            // 让目标会话保持"无记忆"状态，避免后续窗口读取到一条空内容。
            log.info("fork memory skipped: empty source memory, targetSessionKey={}", targetSessionKey);
            return new ForkMemoryResult(0, null, true);
        }
        memoryStore.replaceMessagesStrict(targetSessionKey, trimmed);
        log.info("fork memory from turn inference (degraded), sourceMemorySize={}, copiedMemorySize={}",
                sourceMemory.size(), trimmed.size());
        return new ForkMemoryResult(trimmed.size(), null, true);
    }

    /**
     * 按边界序号取执行记忆快照并切分。
     *
     * <p>产品约束是「运行结束后才允许克隆」，因此命中的快照必然是稳定终态，可直接精确切分，
     * 不再依赖「第 N 个 USER」的轮次推断。
     */
    private SnapshotSlice sliceFromExecutionSnapshot(
            String sourceSessionKey, Integer boundarySeqNum, Integer boundaryRole) {
        if (boundarySeqNum == null) {
            return null;
        }
        AgentExecutionMemoryPojo snapshot =
                executionMemoryMapper.selectFirstCovering(sourceSessionKey, boundarySeqNum);
        if (snapshot == null || snapshot.getContent() == null) {
            return null;
        }
        List<ChatMessage> all;
        try {
            all = codec.decodeAll(snapshot.getContent());
        } catch (RuntimeException e) {
            log.warn("failed to decode execution memory snapshot, executionId={}",
                    snapshot.getExecutionId(), e);
            return null;
        }
        if (all.isEmpty()) {
            return null;
        }
        List<ChatMessage> sliced = sliceByChatMessageDepth(all, boundaryRole, boundarySeqNum, snapshot);
        if (sliced.isEmpty()) {
            return null;
        }
        return new SnapshotSlice(snapshot.getExecutionId(), sliced);
    }

    /**
     * 在快照内按「会话消息序号」切分。
     *
     * <p>快照属于某次具体执行，其消息条数与当时的 USER/AI 消息一一对应。这里复用与轮次推断相同的
     * 语义（USER 边界含该 USER，AI 边界含整轮），但输入是确定的快照而非推断结果，因此不会错位。
     */
    private List<ChatMessage> sliceByChatMessageDepth(
            List<ChatMessage> snapshotMessages, Integer boundaryRole, Integer boundarySeqNum,
            AgentExecutionMemoryPojo snapshot) {
        // 快照的 boundary_seq_num 是「覆盖到哪个 seq」，据此算出快照内的 USER 轮次数，
        // 从而在快照中定位边界所在的轮次（与源消息表一致，不引入新的推断维度）。
        int userTurnsInSnapshot = countUserTurns(snapshotMessages);
        int userTurnsAtBoundary = userTurnsAtSeq(boundarySeqNum, boundaryRole);
        if (userTurnsAtBoundary <= 0 || userTurnsAtBoundary > userTurnsInSnapshot) {
            // 边界轮次超出快照覆盖范围（例如快照被窗口裁剪过），交给兜底路径。
            return java.util.Collections.emptyList();
        }
        List<ChatMessage> result = new ArrayList<ChatMessage>();
        int userSeen = 0;
        for (ChatMessage message : snapshotMessages) {
            if (message == null) {
                continue;
            }
            if (message.type() == ChatMessageType.SYSTEM) {
                result.add(message);
                continue;
            }
            if (message.type() == ChatMessageType.USER) {
                userSeen++;
                if (userSeen > userTurnsAtBoundary) {
                    break;
                }
                result.add(message);
                continue;
            }
            // 边界轮次内的 AI / 工具调用 / 工具结果全部保留。
            if (userSeen <= userTurnsAtBoundary) {
                result.add(message);
            }
        }
        return result;
    }

    private static int countUserTurns(List<ChatMessage> messages) {
        int count = 0;
        for (ChatMessage message : messages) {
            if (message != null && message.type() == ChatMessageType.USER) {
                count++;
            }
        }
        return count;
    }

    /**
     * 由边界消息的 seq_num 推算它落在第几个 USER 轮次。
     *
     * <p>USER 消息占奇数位、AI 占偶数位（seq 从 1 开始），AI 边界归属于它所在的那一轮。
     */
    private static int userTurnsAtSeq(Integer boundarySeqNum, Integer boundaryRole) {
        if (boundarySeqNum == null || boundarySeqNum <= 0) {
            return 0;
        }
        return (boundarySeqNum + 1) / 2;
    }

    private static final class SnapshotSlice {
        private final String executionId;
        private final List<ChatMessage> messages;

        private SnapshotSlice(String executionId, List<ChatMessage> messages) {
            this.executionId = executionId;
            this.messages = messages;
        }
    }

    /**
     * 按分支边界裁剪记忆。
     *
     * <p>边界语义：
     * <ul>
     *   <li>边界是 USER 消息：保留到该 USER 为止。</li>
     *   <li>边界是 AI 消息：保留到该 USER 轮次之后的所有 AI / 工具结果，直到下一个 USER 之前。</li>
     * </ul>
     */
    List<ChatMessage> trim(List<ChatMessage> sourceMemory, List<AgentSessionMessagePojo> copiedMessages) {
        if (sourceMemory == null || sourceMemory.isEmpty()) {
            // 源会话尚未产生任何 Agent 记忆（例如历史消息来自更早版本），
            // 此时分支只保留页面历史，属于可接受的降级；但不能静默写入错误内容。
            return Collections.emptyList();
        }
        if (copiedMessages == null || copiedMessages.isEmpty()) {
            return Collections.emptyList();
        }

        List<ChatMessage> systemMessages = new ArrayList<ChatMessage>();
        List<ChatMessage> conversation = new ArrayList<ChatMessage>();
        for (ChatMessage message : sourceMemory) {
            if (message != null && message.type() == ChatMessageType.SYSTEM) {
                if (systemMessages.isEmpty()) {
                    systemMessages.add(message);
                }
                continue;
            }
            conversation.add(message);
        }

        int userTurnCount = countUser(copiedMessages);
        if (userTurnCount <= 0) {
            // 没有 USER 边界的复制（理论上不会出现），退化为只保留系统消息。
            return systemMessages;
        }

        // 定位第 userTurnCount 个 USER 在记忆中的下标。
        int currentTurn = 0;
        int lastUserIndex = -1;
        for (int i = 0; i < conversation.size(); i++) {
            ChatMessage message = conversation.get(i);
            if (message != null && message.type() == ChatMessageType.USER) {
                currentTurn++;
                if (currentTurn == userTurnCount) {
                    lastUserIndex = i;
                    break;
                }
            }
        }
        if (lastUserIndex < 0) {
            throw new IllegalStateException("当前消息已超出 Agent 记忆窗口，无法精确创建分支");
        }

        AgentSessionMessagePojo boundary = copiedMessages.get(copiedMessages.size() - 1);
        int endExclusive;
        if (SessionMessageRoleEnum.USER.getCode().equals(boundary.getRoleType())) {
            endExclusive = lastUserIndex + 1;
        } else {
            // AI 边界：同一轮内的 AI 与工具结果全部保留，直到下一个 USER 之前。
            endExclusive = conversation.size();
            for (int i = lastUserIndex + 1; i < conversation.size(); i++) {
                ChatMessage message = conversation.get(i);
                if (message != null && message.type() == ChatMessageType.USER) {
                    endExclusive = i;
                    break;
                }
            }
        }

        List<ChatMessage> result = new ArrayList<ChatMessage>(systemMessages.size() + endExclusive);
        result.addAll(systemMessages);
        result.addAll(conversation.subList(0, endExclusive));
        return result;
    }

    private static int countUser(List<AgentSessionMessagePojo> messages) {
        int count = 0;
        for (AgentSessionMessagePojo message : messages) {
            if (message != null && SessionMessageRoleEnum.USER.getCode().equals(message.getRoleType())) {
                count++;
            }
        }
        return count;
    }
}
