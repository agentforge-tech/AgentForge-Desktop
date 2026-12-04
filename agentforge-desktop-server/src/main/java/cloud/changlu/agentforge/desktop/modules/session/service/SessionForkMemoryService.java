package cloud.changlu.agentforge.desktop.modules.session.service;

import cloud.changlu.agentforge.desktop.modules.chat.dao.AgentExecutionMemoryMapper;
import cloud.changlu.agentforge.desktop.modules.chat.domain.AgentExecutionMemoryPojo;
import cloud.changlu.agentforge.desktop.store.SqliteChatMemoryStore;
import org.springframework.stereotype.Service;

/** 从 AI 消息对应的执行快照初始化分支会话记忆。 */
@Service
public class SessionForkMemoryService {

    private final SqliteChatMemoryStore memoryStore;
    private final AgentExecutionMemoryMapper executionMemoryMapper;

    public SessionForkMemoryService(SqliteChatMemoryStore memoryStore,
                                    AgentExecutionMemoryMapper executionMemoryMapper) {
        this.memoryStore = memoryStore;
        this.executionMemoryMapper = executionMemoryMapper;
    }

    public static class ForkMemoryResult {
        private final int copiedMemorySize;
        private final String sourceExecutionId;

        public ForkMemoryResult(int copiedMemorySize, String sourceExecutionId) {
            this.copiedMemorySize = copiedMemorySize;
            this.sourceExecutionId = sourceExecutionId;
        }

        public int getCopiedMemorySize() { return copiedMemorySize; }
        public String getSourceExecutionId() { return sourceExecutionId; }
        public boolean isDegraded() { return false; }
    }

    /** 快照与 ai_agent_memory 使用相同编码，可直接复制 content，无需解析 ChatMessage。 */
    public ForkMemoryResult initializeFromMemory(String sourceSessionKey,
                                                 String targetSessionKey,
                                                 String executionId) {
        AgentExecutionMemoryPojo snapshot =
                executionMemoryMapper.selectByExecution(sourceSessionKey, executionId);
        if (snapshot == null || snapshot.getContent() == null
                || snapshot.getMessageCount() == null || snapshot.getMessageCount() <= 0) {
            throw new IllegalStateException("对应执行的 Agent 记忆快照不存在或为空，无法创建分支");
        }
        memoryStore.replaceEncodedMessagesStrict(targetSessionKey, snapshot.getContent());
        return new ForkMemoryResult(snapshot.getMessageCount(), executionId);
    }
}
