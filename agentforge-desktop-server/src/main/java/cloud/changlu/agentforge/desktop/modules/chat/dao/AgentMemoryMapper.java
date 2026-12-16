package cloud.changlu.agentforge.desktop.modules.chat.dao;

import cloud.changlu.agentforge.desktop.modules.chat.domain.AgentMemoryPojo;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * {@code ai_agent_memory} 的数据访问，SQL 见 {@code sqlMapper/chat/AgentMemoryMapper.xml}。
 */
@Mapper
public interface AgentMemoryMapper {

    AgentMemoryPojo selectLatest(@Param("memoryId") String memoryId);

    int insert(AgentMemoryPojo pojo);

    /** 覆盖已有快照；返回 0 表示该 memory_id 尚无记录，调用方需要改为插入。 */
    int updateContent(
            @Param("memoryId") String memoryId,
            @Param("content") String content,
            @Param("modifyTime") String modifyTime);

    int deleteByMemoryId(@Param("memoryId") String memoryId);
}
