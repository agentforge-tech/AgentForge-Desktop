package cloud.changlu.agentforge.desktop.modules.chat.dao;

import cloud.changlu.agentforge.desktop.modules.chat.event.store.StoredMessageEvent;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * {@code ai_agent_session_message_event} 的数据访问，SQL 见
 * {@code sqlMapper/chat/MessageEventMapper.xml}。
 */
@Mapper
public interface MessageEventMapper {

    int insert(StoredMessageEvent event);

    List<StoredMessageEvent> selectAfter(
            @Param("messageId") Long messageId,
            @Param("afterSeq") Long afterSeq,
            @Param("limit") Integer limit);

    List<StoredMessageEvent> selectAll(@Param("messageId") Long messageId);

    Long selectMaxSeq(@Param("messageId") Long messageId);

    int deleteByMessageId(@Param("messageId") Long messageId);
}
