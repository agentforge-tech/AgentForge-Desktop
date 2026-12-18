package cloud.changlu.agentforge.desktop.modules.session.service;

import cloud.changlu.agentforge.desktop.modules.session.dao.AgentSessionMapper;
import cloud.changlu.agentforge.desktop.modules.session.dao.AgentSessionMessageMapper;
import cloud.changlu.agentforge.desktop.modules.session.domain.AgentSessionMessagePojo;
import cloud.changlu.agentforge.desktop.modules.session.domain.AgentSessionMessageStat;
import cloud.changlu.agentforge.desktop.modules.session.domain.AgentSessionPojo;
import cloud.changlu.agentforge.desktop.modules.session.domain.SessionBoardCountVo;
import cloud.changlu.agentforge.desktop.modules.session.domain.SessionForkVo;
import cloud.changlu.agentforge.desktop.modules.session.domain.SessionMessageVo;
import cloud.changlu.agentforge.desktop.modules.session.domain.SessionVo;
import cloud.changlu.agentforge.desktop.modules.session.enums.SessionChannelTypeEnum;
import cloud.changlu.agentforge.desktop.modules.session.enums.SessionMessageRoleEnum;
import cloud.changlu.agentforge.desktop.modules.session.enums.SessionMessageStatusEnum;
import cloud.changlu.agentforge.desktop.modules.session.enums.SessionStatusEnum;
import cloud.changlu.agentforge.desktop.modules.session.util.SessionTitleUtil;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class AgentSessionService {

    private static final Logger log = LoggerFactory.getLogger(AgentSessionService.class);
    private static final DateTimeFormatter FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final int MAX_LIMIT = 50;
    private static final long DEFAULT_USER_ID = 1L;

    private final AgentSessionMapper sessionMapper;
    private final AgentSessionMessageMapper messageMapper;
    private final ObjectMapper objectMapper;
    private final SessionForkMemoryService forkMemoryService;

    public AgentSessionService(
            AgentSessionMapper sessionMapper,
            AgentSessionMessageMapper messageMapper,
            ObjectMapper objectMapper,
            SessionForkMemoryService forkMemoryService) {
        this.sessionMapper = sessionMapper;
        this.messageMapper = messageMapper;
        this.objectMapper = objectMapper;
        this.forkMemoryService = forkMemoryService;
    }

    @Transactional(rollbackFor = Exception.class)
    public SessionInitResult initChat(
            String aid,
            String sessionId,
            String message,
            Long modelId,
            Long userId,
            Long workspaceId,
            String workspacePath) {
        return initChat(aid, sessionId, message, modelId, userId, workspaceId, workspacePath, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public SessionInitResult initChat(
            String aid,
            String sessionId,
            String message,
            Long modelId,
            Long userId,
            Long workspaceId,
            String workspacePath,
            String reqJson) {
        return initChat(
                aid,
                sessionId,
                message,
                modelId,
                userId,
                workspaceId,
                workspacePath,
                reqJson,
                null);
    }

    /**
     * @param channelType 会话渠道类别（{@link SessionChannelTypeEnum}）；仅新建会话时写入， 已存在会话不改动。为空时默认正常对话。
     */
    @Transactional(rollbackFor = Exception.class)
    public SessionInitResult initChat(
            String aid,
            String sessionId,
            String message,
            Long modelId,
            Long userId,
            Long workspaceId,
            String workspacePath,
            String reqJson,
            Integer channelType) {
        if (aid == null || aid.trim().isEmpty()) {
            throw new IllegalArgumentException("aid 不能为空");
        }
        if (message == null || message.trim().isEmpty()) {
            throw new IllegalArgumentException("对话内容不能为空");
        }
        String trimmedMessage = message.trim();
        String resolvedSessionId =
                sessionId == null || sessionId.trim().isEmpty()
                        ? UUID.randomUUID().toString()
                        : sessionId.trim();
        String now = now();
        long user = userId == null ? DEFAULT_USER_ID : userId;

        AgentSessionPojo session = sessionMapper.selectBySessionIdAndAid(resolvedSessionId, aid);
        boolean created = false;
        if (session == null) {
            created = true;
            session = new AgentSessionPojo();
            session.setSessionId(resolvedSessionId);
            session.setAid(aid);
            session.setTitle(SessionTitleUtil.resolve(trimmedMessage));
            session.setStatus(SessionStatusEnum.IDLE.getCode());
            session.setModelId(modelId);
            session.setWorkspaceId(workspaceId);
            session.setWorkspacePath(workspacePath);
            session.setPinOrder(0);
            session.setCreateUserId(user);
            session.setIsDeleted(0);
            session.setChannelType(
                    channelType == null ? SessionChannelTypeEnum.NORMAL.getCode() : channelType);
            session.setCreateTime(now);
            session.setModifyTime(now);
            sessionMapper.insert(session);
        } else {
            sessionMapper.touch(session.getId(), now);
            if ((session.getWorkspacePath() == null || session.getWorkspacePath().trim().isEmpty())
                    && workspacePath != null
                    && !workspacePath.trim().isEmpty()) {
                sessionMapper.updateWorkspace(session.getId(), workspaceId, workspacePath, now);
                session.setWorkspaceId(workspaceId);
                session.setWorkspacePath(workspacePath);
            }
            if (modelId != null) {
                sessionMapper.updateModelId(session.getId(), modelId, now);
                session.setModelId(modelId);
            }
        }

        Integer maxSeq = messageMapper.selectMaxSeqNum(session.getId());
        int userSeq = (maxSeq == null ? 0 : maxSeq) + 1;
        int aiSeq = userSeq + 1;

        AgentSessionMessagePojo userMessage = new AgentSessionMessagePojo();
        userMessage.setSessionId(session.getId());
        userMessage.setSeqNum(userSeq);
        userMessage.setRoleType(SessionMessageRoleEnum.USER.getCode());
        userMessage.setStatus(SessionMessageStatusEnum.SUCCEEDED.getCode());
        userMessage.setContent(trimmedMessage);
        userMessage.setReq(reqJson);
        userMessage.setCreateUserId(user);
        userMessage.setIsDeleted(0);
        userMessage.setCreateTime(now);
        userMessage.setModifyTime(now);
        messageMapper.insert(userMessage);

        AgentSessionMessagePojo aiMessage = new AgentSessionMessagePojo();
        aiMessage.setSessionId(session.getId());
        aiMessage.setSeqNum(aiSeq);
        aiMessage.setRoleType(SessionMessageRoleEnum.AI.getCode());
        aiMessage.setStatus(SessionMessageStatusEnum.CREATED.getCode());
        aiMessage.setModelId(modelId);
        aiMessage.setCreateUserId(user);
        aiMessage.setIsDeleted(0);
        aiMessage.setCreateTime(now);
        aiMessage.setModifyTime(now);
        messageMapper.insert(aiMessage);

        return new SessionInitResult(
                resolvedSessionId,
                session.getId(),
                userMessage.getId(),
                aiMessage.getId(),
                aiSeq,
                session.getTitle(),
                created);
    }

    public List<SessionVo> listNormal(String aid, Integer limit) {
        return listNormal(aid, limit, null);
    }

    public List<SessionVo> listNormal(String aid, Integer limit, Integer offset) {
        if (aid == null || aid.trim().isEmpty()) {
            throw new IllegalArgumentException("aid 不能为空");
        }
        // limit 缺省或 <= 0 表示不限条数：左栏与工作空间分组需要完整展示历史会话。
        if (limit == null || limit <= 0) {
            return toVoList(sessionMapper.selectAllNormalList(aid.trim()));
        }
        int size = Math.min(limit, MAX_LIMIT);
        int start = (offset == null || offset < 0) ? 0 : offset;
        return toVoList(sessionMapper.selectNormalList(aid.trim(), size, start));
    }

    public List<SessionVo> listTop(String aid) {
        if (aid == null || aid.trim().isEmpty()) {
            throw new IllegalArgumentException("aid 不能为空");
        }
        return toVoList(sessionMapper.selectTopList(aid.trim()));
    }

    /** 看板「运行中」全量列表（仅 status=1）。 */
    public List<SessionVo> listRunning(String aid) {
        if (aid == null || aid.trim().isEmpty()) {
            throw new IllegalArgumentException("aid 不能为空");
        }
        return toVoList(sessionMapper.selectRunningList(aid.trim()));
    }

    /** 看板「等待审批」全量列表（仅 status=5）。 */
    public List<SessionVo> listWaiting(String aid) {
        if (aid == null || aid.trim().isEmpty()) {
            throw new IllegalArgumentException("aid 不能为空");
        }
        return toVoList(sessionMapper.selectWaitingList(aid.trim()));
    }

    /** 看板「已完成」分页列表。 */
    public List<SessionVo> listDone(String aid, Integer limit, Integer offset) {
        if (aid == null || aid.trim().isEmpty()) {
            throw new IllegalArgumentException("aid 不能为空");
        }
        int size = (limit == null || limit <= 0) ? MAX_LIMIT : Math.min(limit, MAX_LIMIT);
        int start = (offset == null || offset < 0) ? 0 : offset;
        return toVoList(sessionMapper.selectDoneList(aid.trim(), size, start));
    }

    /** 看板真实状态计数：运行中(1) / 等待审批(5) / 已完成(0,2,3,4)。 */
    public SessionBoardCountVo boardCount(String aid) {
        if (aid == null || aid.trim().isEmpty()) {
            throw new IllegalArgumentException("aid 不能为空");
        }
        int running = 0;
        int waiting = 0;
        int done = 0;
        for (java.util.Map<String, Object> row : sessionMapper.countByStatus(aid.trim())) {
            int status = toInt(row.get("status"));
            int total = toInt(row.get("total"));
            if (status == SessionStatusEnum.RUNNING.getCode()) {
                running += total;
            } else if (status == SessionStatusEnum.WAITING_HITL.getCode()) {
                waiting += total;
            } else {
                done += total;
            }
        }
        return new SessionBoardCountVo(running, waiting, done);
    }

    private static int toInt(Object value) {
        if (value == null) {
            return 0;
        }
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException error) {
            return 0;
        }
    }

    public SessionVo detail(Long sessionId) {
        AgentSessionPojo session = requireOwned(sessionId);
        SessionVo vo = toVo(session);
        vo.setContext(parseContext(session.getContext()));
        return vo;
    }

    @Transactional(rollbackFor = Exception.class)
    public boolean updateContext(Long sessionId, JsonNode context) {
        AgentSessionPojo session = requireOwned(sessionId);
        String raw = null;
        if (context != null && !context.isNull()) {
            try {
                raw = objectMapper.writeValueAsString(context);
            } catch (Exception e) {
                throw new IllegalArgumentException("会话上下文格式不合法");
            }
        }
        sessionMapper.updateContext(session.getId(), raw);
        return true;
    }

    @Transactional(rollbackFor = Exception.class)
    public boolean setTop(Long sessionId, boolean top) {
        AgentSessionPojo session = requireOwned(sessionId);
        String now = now();
        if (!top) {
            sessionMapper.updatePinOrder(session.getId(), 0, now);
            return true;
        }
        Integer max = sessionMapper.selectMaxPinOrder();
        sessionMapper.updatePinOrder(session.getId(), (max == null ? 0 : max) + 1, now);
        return true;
    }

    @Transactional(rollbackFor = Exception.class)
    public SessionVo changeTitle(Long sessionId, String title) {
        if (title == null || title.trim().isEmpty()) {
            throw new IllegalArgumentException("会话标题不能为空");
        }
        AgentSessionPojo session = requireOwned(sessionId);
        String trimmed = title.trim();
        String now = now();
        sessionMapper.updateTitle(session.getId(), trimmed, now);
        session.setTitle(trimmed);
        session.setModifyTime(now);
        return toVo(session);
    }

    /** 后台智能标题的条件更新：如果用户已经手动改名，或其他流程已经更新过标题，则放弃覆盖。 */
    @Transactional(rollbackFor = Exception.class)
    public boolean updateGeneratedTitleIfUnchanged(
            Long sessionId, String expectedTitle, String generatedTitle) {
        if (sessionId == null
                || expectedTitle == null
                || generatedTitle == null
                || generatedTitle.trim().isEmpty()) {
            return false;
        }
        String title = generatedTitle.trim();
        return sessionMapper.updateGeneratedTitleIfUnchanged(sessionId, expectedTitle, title) > 0;
    }

    @Transactional(rollbackFor = Exception.class)
    public boolean delete(Long sessionId) {
        AgentSessionPojo session = requireOwned(sessionId);
        String now = now();
        sessionMapper.logicDelete(session.getId(), now);
        messageMapper.logicDeleteBySessionId(session.getId(), now);
        return true;
    }

    public List<SessionMessageVo> listMessages(Long sessionId) {
        AgentSessionPojo session = requireOwned(sessionId);
        List<AgentSessionMessagePojo> messages = messageMapper.selectBySessionId(session.getId());
        List<SessionMessageVo> result = new ArrayList<SessionMessageVo>(messages.size());
        for (AgentSessionMessagePojo message : messages) {
            result.add(toMessageVo(session, message));
        }
        return result;
    }

    /**
     * 从指定历史消息复制出一个新的分支会话。
     *
     * <p>事务边界覆盖三步：新会话、复制消息快照、目标记忆初始化。任一步失败都整体回滚， 避免返回“页面有历史但 Agent 没有上下文”的半成品分支。
     */
    @Transactional(rollbackFor = Exception.class)
    public SessionForkVo forkSession(Long sourceSessionId, Long sourceMessageId) {
        // 1. 校验源会话和分支边界。
        AgentSessionPojo source = requireOwned(sourceSessionId);
        AgentSessionMessagePojo boundary = requireForkableMessage(source, sourceMessageId);

        // 2. 创建独立的新会话，并用一条 INSERT ... SELECT 复制边界及之前的历史消息。
        String now = now();
        AgentSessionPojo target = buildForkedSession(source, now);
        sessionMapper.insertWithContext(target);

        int copiedMessageCount =
                messageMapper.insertForkedUntil(
                        source.getId(), target.getId(), boundary.getSeqNum());
        if (copiedMessageCount <= 0) {
            throw new IllegalArgumentException("源会话没有可复制内容");
        }

        // 3. AI 边界消息自带 execution_id，用它定位该轮结束时的完整记忆快照。
        if (boundary.getExecutionId() == null || boundary.getExecutionId().trim().isEmpty()) {
            throw new IllegalStateException("边界消息缺少对应执行 ID，无法复制 Agent 记忆");
        }
        // 4. 按 execution_id 读取执行记忆快照，将原始 content 写入新会话的 memory_id。
        //    任一步失败均由当前事务回滚，避免生成只有页面历史、缺少 Agent 上下文的分支。
        SessionForkMemoryService.ForkMemoryResult memoryResult =
                forkMemoryService.initializeFromMemory(
                        source.getSessionId(), target.getSessionId(), boundary.getExecutionId());

        // 5. 返回新会话与记忆来源，供前端打开分支会话。
        SessionVo sessionVo = toVo(target);
        sessionVo.setContext(parseContext(target.getContext()));
        sessionVo.setMessageCount(copiedMessageCount);
        sessionVo.setLastMessageAt(messageMapper.selectLastMessageTime(target.getId()));

        SessionForkVo result = new SessionForkVo();
        result.setSession(sessionVo);
        result.setSourceSessionId(source.getId());
        result.setSourceMessageId(boundary.getId());
        result.setCopiedMessageCount(copiedMessageCount);
        result.setCopiedToSeqNum(boundary.getSeqNum());
        result.setSourceExecutionId(memoryResult.getSourceExecutionId());
        result.setDegradedMemory(memoryResult.isDegraded());
        log.info(
                "session forked, sourceSessionPk={}, sourceMessageId={}, targetSessionPk={},"
                        + " copiedMessages={}, copiedMemory={}, sourceExecutionId={}, degradedMemory={}",
                source.getId(),
                boundary.getId(),
                target.getId(),
                copiedMessageCount,
                memoryResult.getCopiedMemorySize(),
                memoryResult.getSourceExecutionId(),
                memoryResult.isDegraded());
        return result;
    }

    /** 校验边界消息归属、删除标记与可复制状态，保证分支边界是稳定快照。 */
    private AgentSessionMessagePojo requireForkableMessage(
            AgentSessionPojo source, Long sourceMessageId) {
        if (sourceMessageId == null) {
            throw new IllegalArgumentException("消息不属于源会话");
        }
        AgentSessionMessagePojo message = messageMapper.selectById(sourceMessageId);
        if (message == null || !source.getId().equals(message.getSessionId())) {
            throw new IllegalArgumentException("消息不属于源会话");
        }
        if (!SessionMessageRoleEnum.AI.getCode().equals(message.getRoleType())) {
            throw new IllegalArgumentException("只能从 AI 回复消息创建分支");
        }
        Integer status = message.getStatus();
        boolean forkable =
                SessionMessageStatusEnum.SUCCEEDED.getCode().equals(status)
                        || SessionMessageStatusEnum.FAILED.getCode().equals(status)
                        || SessionMessageStatusEnum.CANCELLED.getCode().equals(status)
                        || SessionMessageStatusEnum.TIMEOUT_CANCELLED.getCode().equals(status);
        if (!forkable) {
            throw new IllegalArgumentException("当前消息尚未完成，暂不能创建分支");
        }
        return message;
    }

    /** 组装分支会话：新 UUID、当前时间、不置顶，其余配置继承源会话。 */
    private AgentSessionPojo buildForkedSession(AgentSessionPojo source, String now) {
        AgentSessionPojo target = new AgentSessionPojo();
        target.setSessionId(UUID.randomUUID().toString());
        target.setAid(source.getAid());
        target.setTitle(forkTitle(source.getTitle()));
        target.setStatus(SessionStatusEnum.IDLE.getCode());
        target.setModelId(source.getModelId());
        target.setWorkspaceId(source.getWorkspaceId());
        target.setWorkspacePath(source.getWorkspacePath());
        target.setContext(source.getContext());
        target.setPinOrder(0);
        target.setCreateUserId(source.getCreateUserId());
        target.setIsDeleted(0);
        // 分支会话由用户操作产生，归入正常对话渠道。
        target.setChannelType(SessionChannelTypeEnum.NORMAL.getCode());
        target.setCreateTime(now);
        target.setModifyTime(now);
        return target;
    }

    /** 分支标题：原标题 + （分支），并按现有标题长度规则截断。 */
    private static String forkTitle(String sourceTitle) {
        String base =
                sourceTitle == null || sourceTitle.trim().isEmpty()
                        ? SessionTitleUtil.DEFAULT_TITLE
                        : sourceTitle.trim();
        String suffix = "（分支）";
        int maxBase = SessionTitleUtil.TITLE_MAX_LENGTH - suffix.codePointCount(0, suffix.length());
        if (base.codePointCount(0, base.length()) > maxBase) {
            base = base.substring(0, base.offsetByCodePoints(0, maxBase));
        }
        return base + suffix;
    }

    public AgentSessionPojo requireOwned(Long sessionId) {
        if (sessionId == null) {
            throw new IllegalArgumentException("sessionId 不能为空");
        }
        AgentSessionPojo session = sessionMapper.selectById(sessionId);
        if (session == null) {
            throw new IllegalArgumentException("会话不存在或已被删除");
        }
        return session;
    }

    private List<SessionVo> toVoList(List<AgentSessionPojo> sessions) {
        List<SessionVo> result = new ArrayList<SessionVo>(sessions.size());
        if (sessions.isEmpty()) {
            return result;
        }
        // 批量列表用一条分组查询补齐统计，避免逐会话 N+1 查询。
        // 分组结果里没有的会话说明尚无消息，统计直接取默认值，不再回退单条 SQL。
        Map<Long, AgentSessionMessageStat> stats = loadMessageStats();
        for (AgentSessionPojo session : sessions) {
            result.add(toVo(session, stats.get(session.getId()), true));
        }
        return result;
    }

    private Map<Long, AgentSessionMessageStat> loadMessageStats() {
        List<AgentSessionMessageStat> rows = messageMapper.selectStatsGroupBySession();
        Map<Long, AgentSessionMessageStat> stats = new HashMap<Long, AgentSessionMessageStat>();
        if (rows == null) return stats;
        for (AgentSessionMessageStat row : rows) {
            if (row != null && row.getSessionId() != null) {
                stats.put(row.getSessionId(), row);
            }
        }
        return stats;
    }

    private JsonNode parseContext(String raw) {
        if (raw == null || raw.trim().isEmpty()) return null;
        try {
            return objectMapper.readTree(raw);
        } catch (Exception e) {
            return null;
        }
    }

    private SessionVo toVo(AgentSessionPojo session) {
        return toVo(session, null, false);
    }

    /**
     * 组装会话 VO。
     *
     * @param stat 批量统计结果，可为 null
     * @param bulk 是否批量场景：true 时不再回退单条 SQL，缺失统计按“无消息”处理
     */
    private SessionVo toVo(AgentSessionPojo session, AgentSessionMessageStat stat, boolean bulk) {
        SessionVo vo = new SessionVo();
        vo.setId(session.getId());
        vo.setSessionId(session.getSessionId());
        vo.setAid(session.getAid());
        vo.setTitle(session.getTitle());
        vo.setStatus(session.getStatus());
        vo.setModelId(session.getModelId());
        vo.setWorkspaceId(session.getWorkspaceId());
        vo.setWorkspacePath(session.getWorkspacePath());
        vo.setTopOrder(session.getPinOrder());
        vo.setCreateTime(session.getCreateTime());
        vo.setModifyTime(session.getModifyTime());
        vo.setRunning(SessionStatusEnum.RUNNING.getCode().equals(session.getStatus()));
        if (stat != null) {
            vo.setMessageCount(stat.getMessageCount() == null ? 0 : stat.getMessageCount());
            vo.setLastMessageAt(stat.getLastMessageAt());
        } else if (bulk) {
            vo.setMessageCount(0);
            vo.setLastMessageAt(null);
        } else {
            vo.setMessageCount(messageMapper.countBySessionId(session.getId()));
            vo.setLastMessageAt(messageMapper.selectLastMessageTime(session.getId()));
        }
        return vo;
    }

    private SessionMessageVo toMessageVo(
            AgentSessionPojo session, AgentSessionMessagePojo message) {
        SessionMessageVo vo = new SessionMessageVo();
        vo.setId(message.getId());
        vo.setSessionRefId(message.getSessionId());
        vo.setSessionId(session.getSessionId());
        vo.setSeqNum(message.getSeqNum());
        vo.setRoleType(message.getRoleType());
        vo.setStatus(message.getStatus());
        vo.setStartedAt(message.getStartedAt());
        vo.setFinishedAt(message.getFinishedAt());
        vo.setElapsedMs(message.getElapsedMs());
        vo.setModelId(message.getModelId());
        vo.setContentText(message.getContent());
        vo.setEvents(message.getEvents());
        vo.setReq(message.getReq());
        vo.setCreateTime(message.getCreateTime());
        vo.setModifyTime(message.getModifyTime());
        return vo;
    }

    private static String now() {
        return LocalDateTime.now().format(FORMATTER);
    }

    public static class SessionInitResult {
        private final String sessionId;
        private final Long sessionPk;
        private final Long userMessageId;
        private final Long aiMessageId;
        private final Integer aiSeqNum;
        private final String title;
        private final boolean created;

        public SessionInitResult(
                String sessionId,
                Long sessionPk,
                Long userMessageId,
                Long aiMessageId,
                Integer aiSeqNum,
                String title,
                boolean created) {
            this.sessionId = sessionId;
            this.sessionPk = sessionPk;
            this.userMessageId = userMessageId;
            this.aiMessageId = aiMessageId;
            this.aiSeqNum = aiSeqNum;
            this.title = title;
            this.created = created;
        }

        public String getSessionId() {
            return sessionId;
        }

        public Long getSessionPk() {
            return sessionPk;
        }

        public Long getUserMessageId() {
            return userMessageId;
        }

        public Long getAiMessageId() {
            return aiMessageId;
        }

        public Integer getAiSeqNum() {
            return aiSeqNum;
        }

        public String getTitle() {
            return title;
        }

        public boolean isCreated() {
            return created;
        }
    }
}
