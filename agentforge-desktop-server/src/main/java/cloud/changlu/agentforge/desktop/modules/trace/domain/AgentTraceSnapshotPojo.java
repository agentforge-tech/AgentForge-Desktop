package cloud.changlu.agentforge.desktop.modules.trace.domain;

/**
 * {@code ai_agent_trace_snapshot} 的持久化对象。
 *
 * <p>字段与表列一一对应；完整协议仍以 {@code snapshotJson} 为准，拆列字段仅用于本地检索与粗略统计。
 */
public class AgentTraceSnapshotPojo {

    private Long id;
    private String memoryId;
    private String aid;
    private Integer questionRound;
    private Integer step;
    private String snapshotKind;
    private Long startedAt;
    private Long finishedAt;
    private Long durationMs;
    private Long modelDurationMs;
    private Long toolDurationMs;
    private Long inputTokens;
    private Long outputTokens;
    private Long totalTokens;
    private Long cachedTokens;
    private Integer finished;
    private String status;
    private String error;
    private String snapshotJson;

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

    public String getAid() {
        return aid;
    }

    public void setAid(String aid) {
        this.aid = aid;
    }

    public Integer getQuestionRound() {
        return questionRound;
    }

    public void setQuestionRound(Integer questionRound) {
        this.questionRound = questionRound;
    }

    public Integer getStep() {
        return step;
    }

    public void setStep(Integer step) {
        this.step = step;
    }

    public String getSnapshotKind() {
        return snapshotKind;
    }

    public void setSnapshotKind(String snapshotKind) {
        this.snapshotKind = snapshotKind;
    }

    public Long getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(Long startedAt) {
        this.startedAt = startedAt;
    }

    public Long getFinishedAt() {
        return finishedAt;
    }

    public void setFinishedAt(Long finishedAt) {
        this.finishedAt = finishedAt;
    }

    public Long getDurationMs() {
        return durationMs;
    }

    public void setDurationMs(Long durationMs) {
        this.durationMs = durationMs;
    }

    public Long getModelDurationMs() {
        return modelDurationMs;
    }

    public void setModelDurationMs(Long modelDurationMs) {
        this.modelDurationMs = modelDurationMs;
    }

    public Long getToolDurationMs() {
        return toolDurationMs;
    }

    public void setToolDurationMs(Long toolDurationMs) {
        this.toolDurationMs = toolDurationMs;
    }

    public Long getInputTokens() {
        return inputTokens;
    }

    public void setInputTokens(Long inputTokens) {
        this.inputTokens = inputTokens;
    }

    public Long getOutputTokens() {
        return outputTokens;
    }

    public void setOutputTokens(Long outputTokens) {
        this.outputTokens = outputTokens;
    }

    public Long getTotalTokens() {
        return totalTokens;
    }

    public void setTotalTokens(Long totalTokens) {
        this.totalTokens = totalTokens;
    }

    public Long getCachedTokens() {
        return cachedTokens;
    }

    public void setCachedTokens(Long cachedTokens) {
        this.cachedTokens = cachedTokens;
    }

    public Integer getFinished() {
        return finished;
    }

    public void setFinished(Integer finished) {
        this.finished = finished;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getError() {
        return error;
    }

    public void setError(String error) {
        this.error = error;
    }

    public String getSnapshotJson() {
        return snapshotJson;
    }

    public void setSnapshotJson(String snapshotJson) {
        this.snapshotJson = snapshotJson;
    }
}
