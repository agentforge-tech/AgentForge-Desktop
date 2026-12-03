package cloud.changlu.agentforge.desktop.modules.chat.domain;

/**
 * 对应 ai_agent_memory 的一条 Agent 记忆快照。
 *
 * <p>{@code memoryId} 是会话 UUID（{@code ai_agent_session.session_id}），{@code content} 是
 * AgentForge {@code ChatMessage} 列表的 JSON 编码结果，由 {@code ChatMessageCodec} 负责编解码。
 */
public class AgentMemoryPojo {
    private Long id;
    private String memoryId;
    private String content;
    private String createTime;
    private String modifyTime;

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

    public String getModifyTime() {
        return modifyTime;
    }

    public void setModifyTime(String modifyTime) {
        this.modifyTime = modifyTime;
    }
}
