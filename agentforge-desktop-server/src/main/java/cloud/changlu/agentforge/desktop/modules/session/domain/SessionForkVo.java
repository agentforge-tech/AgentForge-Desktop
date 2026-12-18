package cloud.changlu.agentforge.desktop.modules.session.domain;

/**
 * 复制会话（分支）结果。
 *
 * <p>{@code session} 直接复用左栏列表使用的 {@link SessionVo}，前端刷新列表后可以直接用它定位并选中新会话； 其余字段只用于提示、埋点与测试断言。
 */
public class SessionForkVo {
    private SessionVo session;
    private Long sourceSessionId;
    private Long sourceMessageId;
    private int copiedMessageCount;
    private Integer copiedToSeqNum;

    /** 取用的源执行记忆所属 execution_id；回退轮次推断时为空。 */
    private String sourceExecutionId;

    /** true 表示未命中执行记忆快照、走了轮次推断兜底，上下文可能不精确。 */
    private boolean degradedMemory;

    public SessionVo getSession() {
        return session;
    }

    public void setSession(SessionVo session) {
        this.session = session;
    }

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

    public int getCopiedMessageCount() {
        return copiedMessageCount;
    }

    public void setCopiedMessageCount(int copiedMessageCount) {
        this.copiedMessageCount = copiedMessageCount;
    }

    public Integer getCopiedToSeqNum() {
        return copiedToSeqNum;
    }

    public void setCopiedToSeqNum(Integer copiedToSeqNum) {
        this.copiedToSeqNum = copiedToSeqNum;
    }

    public String getSourceExecutionId() {
        return sourceExecutionId;
    }

    public void setSourceExecutionId(String sourceExecutionId) {
        this.sourceExecutionId = sourceExecutionId;
    }

    public boolean isDegradedMemory() {
        return degradedMemory;
    }

    public void setDegradedMemory(boolean degradedMemory) {
        this.degradedMemory = degradedMemory;
    }
}
