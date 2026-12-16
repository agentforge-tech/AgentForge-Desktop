package cloud.changlu.agentforge.desktop.modules.preview.dao;

import cloud.changlu.agentforge.desktop.modules.preview.domain.SessionPreviewPojo;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface SessionPreviewMapper {

    @Select("SELECT * FROM ai_agent_session_preview WHERE session_id=#{sessionId} LIMIT 1")
    SessionPreviewPojo selectBySessionId(@Param("sessionId") String sessionId);

    @Insert("INSERT INTO ai_agent_session_preview(session_id,preview_content,create_time,modify_time)"
            + " VALUES(#{sessionId},#{previewContent},#{createTime},#{modifyTime})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(SessionPreviewPojo pojo);

    @Update("UPDATE ai_agent_session_preview SET preview_content=#{previewContent}, modify_time=#{modifyTime} WHERE id=#{id}")
    int updateContentById(
            @Param("id") Long id,
            @Param("previewContent") String previewContent,
            @Param("modifyTime") String modifyTime);
}
