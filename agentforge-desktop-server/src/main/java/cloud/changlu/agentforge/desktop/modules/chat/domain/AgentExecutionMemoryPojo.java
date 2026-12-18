package cloud.changlu.agentforge.desktop.modules.chat.domain;

/**
 * 对应 ai_agent_execution_memory 的一行执行维度记忆快照。
 *
 * <p>与 {@code ai_agent_memory} 的区别：后者的唯一键是会话 UUID 且会被后续执行覆盖， 前者按 {@code (memoryId, executionId)}
 * 追加记录，因此「历史上某次执行那一刻的记忆状态」可被独立读取。
 */
public class AgentExecutionMemoryPojo {
    private Long id;

    /** 会话 UUID，即 ai_agent_session.session_id。 */
    private String memoryId;

    /** 本次执行 ID，来自 AgentChatContext.getExecutionId()。 */
    private String executionId;

    /** 对应的 ai_agent_session_message.id，便于从消息反查执行。 */
    private Long aiMessageId;

    /** 快照完成时的最大 seq_num，分支据此定位边界所属执行。 */
    private Integer boundarySeqNum;

    /** COMPLETED / FAILED / INTERRUPTED。 */
    private String state;

    private Integer messageCount;

    /** ChatMessageCodec 编码结果，与 ai_agent_memory.content 同构。 */
    private String content;

    private String createTime;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getMemoryId() {
        return memoryId;
    }

    public void setMemoryId(String memoryId) {
        this.memoryId = memoryId;
    }

    public String getExecutionId() {
        return executionId;
    }

    public void setExecutionId(String executionId) {
        this.executionId = executionId;
    }

    public Long getAiMessageId() {
        return aiMessageId;
    }

    public void setAiMessageId(Long aiMessageId) {
        this.aiMessageId = aiMessageId;
    }

    public Integer getBoundarySeqNum() {
        return boundarySeqNum;
    }

    public void setBoundarySeqNum(Integer boundarySeqNum) {
        this.boundarySeqNum = boundarySeqNum;
    }

    public String getState() {
        return state;
    }

    public void setState(String state) {
        this.state = state;
    }

    public Integer getMessageCount() {
        return messageCount;
    }

    public void setMessageCount(Integer messageCount) {
        this.messageCount = messageCount;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getCreateTime() {
        return createTime;
    }

    public void setCreateTime(String createTime) {
        this.createTime = createTime;
    }
}
