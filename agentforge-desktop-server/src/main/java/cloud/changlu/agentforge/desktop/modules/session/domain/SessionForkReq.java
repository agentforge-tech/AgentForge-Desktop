package cloud.changlu.agentforge.desktop.modules.session.domain;

/**
 * 复制会话（分支）请求。
 *
 * <p>目标会话 ID 与复制范围全部由服务端按源数据推导，客户端只能指定源会话与边界消息， 避免通过请求篡改复制边界。
 */
public class SessionForkReq {
    /** 源会话数据库主键（即现有接口中的会话 sessionId）。 */
    private Long sourceSessionId;

    /** 源会话中被选中的消息主键，作为分支边界。 */
    private Long sourceMessageId;

    public Long getSourceSessionId() {
        return sourceSessionId;
    }

    public void setSourceSessionId(Long sourceSessionId) {
        this.sourceSessionId = sourceSessionId;
    }

    public Long getSourceMessageId() {
        return sourceMessageId;
    }

    public void setSourceMessageId(Long sourceMessageId) {
        this.sourceMessageId = sourceMessageId;
    }
}
