package cloud.changlu.agentforge.desktop.modules.session.dao;

import cloud.changlu.agentforge.desktop.modules.session.domain.AgentSessionMessagePojo;
import cloud.changlu.agentforge.desktop.modules.session.domain.AgentSessionMessageStat;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface AgentSessionMessageMapper {

    @Select("SELECT COALESCE(MAX(seq_num),0) FROM ai_agent_session_message WHERE session_id=#{sessionId} AND is_deleted=0")
    Integer selectMaxSeqNum(@Param("sessionId") Long sessionId);

    @Select("SELECT * FROM ai_agent_session_message WHERE id=#{id} AND is_deleted=0")
    AgentSessionMessagePojo selectById(@Param("id") Long id);

    @Select("SELECT * FROM ai_agent_session_message WHERE session_id=#{sessionId} AND role_type=2 AND is_deleted=0"
            + " AND status IN(1,2,7,8) ORDER BY seq_num DESC LIMIT 1")
    AgentSessionMessagePojo selectActiveAiMessage(@Param("sessionId") Long sessionId);

    @Insert("INSERT INTO ai_agent_session_message(session_id,seq_num,role_type,status,started_at,finished_at,elapsed_ms,model_id,content,events,req,create_user_id,is_deleted,create_time,modify_time)"
            + " VALUES(#{sessionId},#{seqNum},#{roleType},#{status},#{startedAt},#{finishedAt},#{elapsedMs},#{modelId},#{content},#{events},#{req},#{createUserId},#{isDeleted},#{createTime},#{modifyTime})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(AgentSessionMessagePojo pojo);

    @Select("SELECT * FROM ai_agent_session_message WHERE session_id=#{sessionId} AND is_deleted=0 ORDER BY seq_num ASC")
    List<AgentSessionMessagePojo> selectBySessionId(@Param("sessionId") Long sessionId);

    /** 复制会话：按分支边界取源会话中 {@code seq_num <= maxSeqNum} 的历史消息快照。 */
    @Select("SELECT * FROM ai_agent_session_message WHERE session_id=#{sessionId}"
            + " AND seq_num <= #{maxSeqNum} AND is_deleted=0 ORDER BY seq_num ASC")
    List<AgentSessionMessagePojo> selectBySessionIdUntil(
            @Param("sessionId") Long sessionId, @Param("maxSeqNum") Integer maxSeqNum);

    /**
     * 复制会话：插入历史消息副本，显式写入 {@code execution_id}。
     *
     * <p>单独于 {@link #insert} 存在，是为了在 SQL 层显式表达“分支消息不继承旧执行实例”，
     * 避免后续表结构默认值变化时误复用源任务的执行上下文。
     */
    @Insert("INSERT INTO ai_agent_session_message(session_id,seq_num,role_type,status,started_at,finished_at,elapsed_ms,model_id,content,events,req,execution_id,create_user_id,is_deleted,create_time,modify_time)"
            + " VALUES(#{sessionId},#{seqNum},#{roleType},#{status},#{startedAt},#{finishedAt},#{elapsedMs},#{modelId},#{content},#{events},#{req},#{executionId},#{createUserId},#{isDeleted},#{createTime},#{modifyTime})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertForked(AgentSessionMessagePojo pojo);

    @Update("UPDATE ai_agent_session_message SET status=#{status}, started_at=#{startedAt},"
            + " execution_id=#{executionId}, modify_time=#{modifyTime} WHERE id=#{id}")
    int updateStarted(@Param("id") Long id, @Param("status") Integer status,
                      @Param("startedAt") String startedAt, @Param("executionId") String executionId,
                      @Param("modifyTime") String modifyTime);

    @Update("UPDATE ai_agent_session_message SET status=#{status}, events=#{events}, modify_time=#{modifyTime} WHERE id=#{id}")
    int updateSnapshot(@Param("id") Long id, @Param("status") Integer status,
                       @Param("events") String events, @Param("modifyTime") String modifyTime);

    @Update("UPDATE ai_agent_session_message SET events=#{events}, modify_time=#{modifyTime} WHERE id=#{id} AND is_deleted=0")
    int updateEvents(@Param("id") Long id, @Param("events") String events,
                     @Param("modifyTime") String modifyTime);

    @Update("UPDATE ai_agent_session_message SET status=#{status}, modify_time=#{modifyTime} WHERE id=#{id}")
    int updateStatus(@Param("id") Long id, @Param("status") Integer status,
                     @Param("modifyTime") String modifyTime);

    @Update("UPDATE ai_agent_session_message SET status=#{status}, content=#{content}, events=#{events},"
            + " elapsed_ms=#{elapsedMs}, finished_at=#{finishedAt}, modify_time=#{modifyTime}"
            + " WHERE id=#{id} AND status IN(1,2,7,8) AND is_deleted=0")
    int finish(@Param("id") Long id, @Param("status") Integer status, @Param("content") String content,
               @Param("events") String events, @Param("elapsedMs") Long elapsedMs,
               @Param("finishedAt") String finishedAt, @Param("modifyTime") String modifyTime);

    @Update("UPDATE ai_agent_session_message SET status=7, modify_time=#{modifyTime}"
            + " WHERE id=#{id} AND status IN(1,2,8) AND is_deleted=0")
    int markCancelling(@Param("id") Long id, @Param("modifyTime") String modifyTime);

    @Update("UPDATE ai_agent_session_message SET status=#{status}, elapsed_ms=#{elapsedMs},"
            + " finished_at=#{finishedAt}, modify_time=#{modifyTime}"
            + " WHERE id=#{id} AND status IN(1,2,7,8) AND is_deleted=0")
    int timeoutCancel(@Param("id") Long id, @Param("status") Integer status,
                      @Param("elapsedMs") Long elapsedMs, @Param("finishedAt") String finishedAt,
                      @Param("modifyTime") String modifyTime);

    @Update("UPDATE ai_agent_session_message SET is_deleted=1, modify_time=#{modifyTime} WHERE session_id=#{sessionId}")
    int logicDeleteBySessionId(@Param("sessionId") Long sessionId, @Param("modifyTime") String modifyTime);

    @Select("SELECT COUNT(1) FROM ai_agent_session_message WHERE session_id=#{sessionId} AND is_deleted=0")
    int countBySessionId(@Param("sessionId") Long sessionId);

    @Select("SELECT MAX(COALESCE(finished_at, create_time)) FROM ai_agent_session_message WHERE session_id=#{sessionId} AND is_deleted=0")
    String selectLastMessageTime(@Param("sessionId") Long sessionId);

    /**
     * 批量聚合会话消息数与最后消息时间。
     *
     * <p>会话列表全量返回时，逐会话统计会退化为 N+1 查询；这里用单条 GROUP BY 一次性取齐。
     */
    @Select("SELECT session_id AS sessionId,"
            + " COUNT(1) AS messageCount,"
            + " MAX(COALESCE(finished_at, create_time)) AS lastMessageAt"
            + " FROM ai_agent_session_message WHERE is_deleted=0 GROUP BY session_id")
    List<AgentSessionMessageStat> selectStatsGroupBySession();
}
