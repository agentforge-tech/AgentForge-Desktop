package cloud.changlu.agentforge.desktop.modules.chat.dao;

import cloud.changlu.agentforge.desktop.modules.chat.domain.AgentExecutionMemoryPojo;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * ai_agent_execution_memory 的数据访问。
 *
 * <p>写入使用 UPSERT：同一 {@code (memory_id, execution_id)} 重复收口（重试、中断恢复）只更新不新增。
 */
@Mapper
public interface AgentExecutionMemoryMapper {

    /**
     * 幂等写入执行记忆快照。
     *
     * <p>不能用「先查再插」：两次收口之间存在竞态窗口。SQLite 的 {@code ON CONFLICT} 在唯一索引上原子完成。
     */
    @Insert("INSERT INTO ai_agent_execution_memory("
            + "memory_id,execution_id,ai_message_id,boundary_seq_num,state,message_count,content,create_time)"
            + " VALUES(#{memoryId},#{executionId},#{aiMessageId},#{boundarySeqNum},#{state},"
            + "#{messageCount},#{content},#{createTime})"
            + " ON CONFLICT(memory_id,execution_id) DO UPDATE SET"
            + " ai_message_id=excluded.ai_message_id,"
            + " boundary_seq_num=excluded.boundary_seq_num,"
            + " state=excluded.state,"
            + " message_count=excluded.message_count,"
            + " content=excluded.content")
    int upsert(AgentExecutionMemoryPojo pojo);

    /**
     * 分支定位：找出「第一个覆盖了边界消息」的执行快照。
     *
     * <p>取 {@code boundary_seq_num >= 边界序号} 中最小的那条，它的记忆里必然包含边界消息及其之前的内容。
     */
    @Select("SELECT * FROM ai_agent_execution_memory"
            + " WHERE memory_id=#{memoryId} AND boundary_seq_num >= #{boundarySeqNum}"
            + " ORDER BY boundary_seq_num ASC LIMIT 1")
    AgentExecutionMemoryPojo selectFirstCovering(
            @Param("memoryId") String memoryId, @Param("boundarySeqNum") Integer boundarySeqNum);

    @Select("SELECT * FROM ai_agent_execution_memory"
            + " WHERE memory_id=#{memoryId} AND execution_id=#{executionId} LIMIT 1")
    AgentExecutionMemoryPojo selectByExecution(@Param("memoryId") String memoryId,
                                               @Param("executionId") String executionId);
}
