package com.agentforge.backend.modules.gateway.service;

import java.math.BigDecimal;

/** 单次网关请求的日志上下文：统一 requestId + 请求结束汇总信息。 */
public final class GatewayRequestTrace {
    private final String requestId;
    private final long startedAt;
    private final long userId;

    private String model;
    private boolean stream;
    private Long groupId;
    private Long channelId;
    private Integer httpStatus;
    private Integer inputTokens;
    private Integer outputTokens;
    private Integer cachedTokens;
    private BigDecimal credits;
    private String status = "FAILED";
    private String error;
    private int attempt;
    /** 失败详情：reason/attempts/上游快照，随请求结束日志输出。 */
    private String logInfo;

    public GatewayRequestTrace(String requestId, long startedAt, long userId) {
        this.requestId = requestId;
        this.startedAt = startedAt;
        this.userId = userId;
    }

    public String getRequestId() {
        return requestId;
    }

    public long getStartedAt() {
        return startedAt;
    }

    public long getUserId() {
        return userId;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public boolean isStream() {
        return stream;
    }

    public void setStream(boolean stream) {
        this.stream = stream;
    }

    public Long getGroupId() {
        return groupId;
    }

    public void setGroupId(Long groupId) {
        this.groupId = groupId;
    }

    public Long getChannelId() {
        return channelId;
    }

    public void setChannelId(Long channelId) {
        this.channelId = channelId;
    }

    public Integer getHttpStatus() {
        return httpStatus;
    }

    public void setHttpStatus(Integer httpStatus) {
        this.httpStatus = httpStatus;
    }

    public Integer getInputTokens() {
        return inputTokens;
    }

    public void setInputTokens(Integer inputTokens) {
        this.inputTokens = inputTokens;
    }

    public Integer getOutputTokens() {
        return outputTokens;
    }

    public void setOutputTokens(Integer outputTokens) {
        this.outputTokens = outputTokens;
    }

    public Integer getCachedTokens() {
        return cachedTokens;
    }

    public void setCachedTokens(Integer cachedTokens) {
        this.cachedTokens = cachedTokens;
    }

    public BigDecimal getCredits() {
        return credits;
    }

    public void setCredits(BigDecimal credits) {
        this.credits = credits;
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

    public int getAttempt() {
        return attempt;
    }

    public void setAttempt(int attempt) {
        this.attempt = attempt;
    }

    public String getLogInfo() {
        return logInfo;
    }

    public void setLogInfo(String logInfo) {
        this.logInfo = logInfo;
    }
}
