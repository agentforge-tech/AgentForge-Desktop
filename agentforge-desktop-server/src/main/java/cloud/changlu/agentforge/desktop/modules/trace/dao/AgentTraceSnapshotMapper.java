package cloud.changlu.agentforge.desktop.modules.trace.dao;

import cloud.changlu.agentforge.desktop.modules.trace.domain.AgentTraceSnapshotPojo;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * {@code ai_agent_trace_snapshot} 的数据访问。
 *
 * <p>SQL 统一维护在 {@code sqlMapper/trace/AgentTraceSnapshotMapper.xml}：
 * 同一 {@code (memory_id, question_round, step, finished)} 重复回调（流式收口、异常收口、重试）
 * 只更新不新增。
 */
@Mapper
public interface AgentTraceSnapshotMapper {

    int upsert(AgentTraceSnapshotPojo pojo);

    List<AgentTraceSnapshotPojo> selectByMemoryId(@Param("memoryId") String memoryId);
}
