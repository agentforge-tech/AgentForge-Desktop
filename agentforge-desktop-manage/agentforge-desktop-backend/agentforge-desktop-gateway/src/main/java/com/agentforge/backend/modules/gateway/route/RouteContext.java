package com.agentforge.backend.modules.gateway.route;

import com.agentforge.backend.modules.gateway.domain.enums.GroupRouteStrategy;

/** 一次网关请求的路由上下文：用户、分组、模型与客户端会话信号。 */
public final class RouteContext {
    private final long userId;
    private final long groupId;
    private final String modelCode;
    private final GroupRouteStrategy strategy;
    private final String sessionId;
    private final String promptCacheKey;
    private final String user;
    private final String requestId;

    public RouteContext(
            long userId,
            long groupId,
            String modelCode,
            GroupRouteStrategy strategy,
            String sessionId,
            String promptCacheKey,
            String user) {
        this(userId, groupId, modelCode, strategy, sessionId, promptCacheKey, user, null);
    }

    public RouteContext(
            long userId,
            long groupId,
            String modelCode,
            GroupRouteStrategy strategy,
            String sessionId,
            String promptCacheKey,
            String user,
            String requestId) {
        this.userId = userId;
        this.groupId = groupId;
        this.modelCode = modelCode;
        this.strategy = strategy;
        this.sessionId = sessionId;
        this.promptCacheKey = promptCacheKey;
        this.user = user;
        this.requestId = requestId;
    }

    public long getUserId() {
        return userId;
    }

    public long getGroupId() {
        return groupId;
    }

    public String getModelCode() {
        return modelCode;
    }

    public GroupRouteStrategy getStrategy() {
        return strategy;
    }

    public String getSessionId() {
        return sessionId;
    }

    public String getPromptCacheKey() {
        return promptCacheKey;
    }

    public String getUser() {
        return user;
    }

    public String getRequestId() {
        return requestId;
    }
}
