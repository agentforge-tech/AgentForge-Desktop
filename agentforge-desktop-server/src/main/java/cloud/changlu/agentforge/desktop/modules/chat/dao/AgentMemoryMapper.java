package cloud.changlu.agentforge.desktop.modules.chat.dao;

import cloud.changlu.agentforge.desktop.modules.chat.domain.AgentMemoryPojo;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * ai_agent_memory 的数据访问。
 *
 * <p>记忆按 {@code memory_id}（会话 UUID）一行一条快照，读取时取最新一行，写入时先更新再按需插入，
 * 与 {@code SqliteChatMemoryStore} 的读写语义一一对应。
 */
@Mapper
public interface AgentMemoryMapper {

    /** 取某个 memory_id 的最新一条记忆快照。 */
    @Select("SELECT * FROM ai_agent_memory WHERE memory_id=#{memoryId} ORDER BY id DESC LIMIT 1")
    AgentMemoryPojo selectLatest(@Param("memoryId") String memoryId);

    @Insert("INSERT INTO ai_agent_memory(memory_id,content,create_time,modify_time)"
            + " VALUES(#{memoryId},#{content},#{createTime},#{modifyTime})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(AgentMemoryPojo pojo);

    /** 覆盖已有快照；返回 0 表示该 memory_id 尚无记录，调用方需要改为插入。 */
    @Update("UPDATE ai_agent_memory SET content=#{content}, modify_time=#{modifyTime} WHERE memory_id=#{memoryId}")
    int updateContent(@Param("memoryId") String memoryId,
                      @Param("content") String content,
                      @Param("modifyTime") String modifyTime);

    @Delete("DELETE FROM ai_agent_memory WHERE memory_id=#{memoryId}")
    int deleteByMemoryId(@Param("memoryId") String memoryId);
}
