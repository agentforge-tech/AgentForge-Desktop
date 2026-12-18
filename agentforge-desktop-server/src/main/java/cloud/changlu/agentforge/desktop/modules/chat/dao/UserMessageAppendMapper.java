package cloud.changlu.agentforge.desktop.modules.chat.dao;

import cloud.changlu.agentforge.desktop.modules.chat.domain.UserMessageAppendPojo;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * {@code ai_agent_session_message_append} 的数据访问，SQL 见 {@code
 * sqlMapper/chat/UserMessageAppendMapper.xml}。
 */
@Mapper
public interface UserMessageAppendMapper {

    int insert(UserMessageAppendPojo pojo);

    List<UserMessageAppendPojo> selectPending(
            @Param("sessionId") String sessionId, @Param("status") int status);

    UserMessageAppendPojo selectPendingById(
            @Param("sessionId") String sessionId,
            @Param("id") Long id,
            @Param("status") int status);

    int countPending(@Param("sessionId") String sessionId, @Param("status") int status);

    int deletePendingById(
            @Param("sessionId") String sessionId,
            @Param("id") Long id,
            @Param("status") int status);

    int deleteById(@Param("id") Long id);

    int deleteBySessionId(@Param("sessionId") String sessionId);
}
