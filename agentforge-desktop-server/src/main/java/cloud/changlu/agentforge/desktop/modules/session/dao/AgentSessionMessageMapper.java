package cloud.changlu.agentforge.desktop.modules.session.dao;

import cloud.changlu.agentforge.desktop.modules.session.domain.AgentSessionMessagePojo;
import cloud.changlu.agentforge.desktop.modules.session.domain.AgentSessionMessageStat;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * {@code ai_agent_session_message} 的数据访问，SQL 见 {@code
 * sqlMapper/session/AgentSessionMessageMapper.xml}。
 */
@Mapper
public interface AgentSessionMessageMapper {

    Integer selectMaxSeqNum(@Param("sessionId") Long sessionId);

    AgentSessionMessagePojo selectById(@Param("id") Long id);

    AgentSessionMessagePojo selectActiveAiMessage(@Param("sessionId") Long sessionId);

    int insert(AgentSessionMessagePojo pojo);

    List<AgentSessionMessagePojo> selectBySessionId(@Param("sessionId") Long sessionId);

    int insertForkedUntil(
            @Param("sourceSessionId") Long sourceSessionId,
            @Param("targetSessionId") Long targetSessionId,
            @Param("maxSeqNum") Integer maxSeqNum);

    int updateStarted(
            @Param("id") Long id,
            @Param("status") Integer status,
            @Param("startedAt") String startedAt,
            @Param("executionId") String executionId,
            @Param("modifyTime") String modifyTime);

    int updateSnapshot(
            @Param("id") Long id,
            @Param("status") Integer status,
            @Param("events") String events,
            @Param("modifyTime") String modifyTime);

    int updateEvents(
            @Param("id") Long id,
            @Param("events") String events,
            @Param("modifyTime") String modifyTime);

    int updateStatus(
            @Param("id") Long id,
            @Param("status") Integer status,
            @Param("modifyTime") String modifyTime);

    int finish(
            @Param("id") Long id,
            @Param("status") Integer status,
            @Param("content") String content,
            @Param("events") String events,
            @Param("elapsedMs") Long elapsedMs,
            @Param("finishedAt") String finishedAt,
            @Param("modifyTime") String modifyTime);

    int markCancelling(@Param("id") Long id, @Param("modifyTime") String modifyTime);

    int timeoutCancel(
            @Param("id") Long id,
            @Param("status") Integer status,
            @Param("elapsedMs") Long elapsedMs,
            @Param("finishedAt") String finishedAt,
            @Param("modifyTime") String modifyTime);

    int logicDeleteBySessionId(
            @Param("sessionId") Long sessionId, @Param("modifyTime") String modifyTime);

    int countBySessionId(@Param("sessionId") Long sessionId);

    String selectLastMessageTime(@Param("sessionId") Long sessionId);

    List<AgentSessionMessageStat> selectStatsGroupBySession();
}
