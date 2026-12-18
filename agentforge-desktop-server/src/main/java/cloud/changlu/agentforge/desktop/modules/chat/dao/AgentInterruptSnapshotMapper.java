package cloud.changlu.agentforge.desktop.modules.chat.dao;

import cloud.changlu.agentforge.desktop.modules.chat.domain.AgentInterruptSnapshotPojo;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * {@code ai_agent_interrupt_snapshot} 的数据访问，SQL 见 {@code
 * sqlMapper/chat/AgentInterruptSnapshotMapper.xml}。
 */
@Mapper
public interface AgentInterruptSnapshotMapper {

    int insert(AgentInterruptSnapshotPojo pojo);

    AgentInterruptSnapshotPojo selectByBatchId(@Param("batchId") String batchId);

    AgentInterruptSnapshotPojo selectPendingByMemoryId(@Param("memoryId") String memoryId);

    int claim(@Param("batchId") String batchId, @Param("now") String now);

    int complete(@Param("batchId") String batchId, @Param("now") String now);

    int cancel(@Param("batchId") String batchId, @Param("now") String now);
}
