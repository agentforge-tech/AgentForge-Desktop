package cloud.changlu.agentforge.desktop.modules.chat.dao;

import cloud.changlu.agentforge.desktop.modules.chat.domain.AgentExecutionMemoryPojo;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * {@code ai_agent_execution_memory} 的数据访问，SQL 见 {@code
 * sqlMapper/chat/AgentExecutionMemoryMapper.xml}。
 *
 * <p>写入使用 UPSERT：同一 {@code (memory_id, execution_id)} 重复收口（重试、中断恢复）只更新不新增。
 */
@Mapper
public interface AgentExecutionMemoryMapper {

    int upsert(AgentExecutionMemoryPojo pojo);

    AgentExecutionMemoryPojo selectFirstCovering(
            @Param("memoryId") String memoryId, @Param("boundarySeqNum") Integer boundarySeqNum);

    AgentExecutionMemoryPojo selectByExecution(
            @Param("memoryId") String memoryId, @Param("executionId") String executionId);
}
