package cloud.changlu.agentforge.desktop.modules.session.domain;

/**
 * 会话记忆导出结果。
 *
 * <p>{@code sessionId} 为会话 UUID，与 {@code ai_agent_memory.memory_id} 一致；{@code content} 为记忆快照原始 JSON 文本，前端直接写文件即可。
 */
public class SessionMemoryExportVo {
    private String sessionId;
    private String title;
    private String content;
    private String modifyTime;

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getModifyTime() {
        return modifyTime;
    }

    public void setModifyTime(String modifyTime) {
        this.modifyTime = modifyTime;
    }
}
