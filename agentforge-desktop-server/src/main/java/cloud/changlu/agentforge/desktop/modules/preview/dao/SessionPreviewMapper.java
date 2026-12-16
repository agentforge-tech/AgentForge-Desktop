package cloud.changlu.agentforge.desktop.modules.preview.dao;

import cloud.changlu.agentforge.desktop.modules.preview.domain.SessionPreviewPojo;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * {@code ai_agent_session_preview} 的数据访问，SQL 见
 * {@code sqlMapper/preview/SessionPreviewMapper.xml}。
 */
@Mapper
public interface SessionPreviewMapper {

    SessionPreviewPojo selectBySessionId(@Param("sessionId") String sessionId);

    int insert(SessionPreviewPojo pojo);

    int updateContentById(
            @Param("id") Long id,
            @Param("previewContent") String previewContent,
            @Param("modifyTime") String modifyTime);
}
