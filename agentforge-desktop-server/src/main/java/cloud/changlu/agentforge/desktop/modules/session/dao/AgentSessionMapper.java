package cloud.changlu.agentforge.desktop.modules.session.dao;

import cloud.changlu.agentforge.desktop.modules.session.domain.AgentSessionPojo;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/** {@code ai_agent_session} 的数据访问，SQL 见 {@code sqlMapper/session/AgentSessionMapper.xml}。 */
@Mapper
public interface AgentSessionMapper {

    AgentSessionPojo selectBySessionIdAndAid(
            @Param("sessionId") String sessionId, @Param("aid") String aid);

    AgentSessionPojo selectById(@Param("id") Long id);

    AgentSessionPojo selectBySessionId(@Param("sessionId") String sessionId);

    int insert(AgentSessionPojo pojo);

    int insertWithContext(AgentSessionPojo pojo);

    int touch(@Param("id") Long id, @Param("modifyTime") String modifyTime);

    int updateModelId(
            @Param("id") Long id,
            @Param("modelId") Long modelId,
            @Param("modifyTime") String modifyTime);

    int updateContext(@Param("id") Long id, @Param("context") String context);

    int updateWorkspace(
            @Param("id") Long id,
            @Param("workspaceId") Long workspaceId,
            @Param("workspacePath") String workspacePath,
            @Param("modifyTime") String modifyTime);

    int clearWorkspace(
            @Param("workspaceId") Long workspaceId, @Param("modifyTime") String modifyTime);

    List<AgentSessionPojo> selectNormalList(
            @Param("aid") String aid, @Param("limit") int limit, @Param("offset") int offset);

    List<AgentSessionPojo> selectRunningList(@Param("aid") String aid);

    List<AgentSessionPojo> selectWaitingList(@Param("aid") String aid);

    List<AgentSessionPojo> selectDoneList(
            @Param("aid") String aid, @Param("limit") int limit, @Param("offset") int offset);

    List<Map<String, Object>> countByStatus(@Param("aid") String aid);

    List<AgentSessionPojo> selectAllNormalList(@Param("aid") String aid);

    List<AgentSessionPojo> selectTopList(@Param("aid") String aid);

    int updatePinOrder(
            @Param("id") Long id,
            @Param("pinOrder") Integer pinOrder,
            @Param("modifyTime") String modifyTime);

    Integer selectMaxPinOrder();

    int updateTitle(
            @Param("id") Long id,
            @Param("title") String title,
            @Param("modifyTime") String modifyTime);

    int updateGeneratedTitleIfUnchanged(
            @Param("id") Long id,
            @Param("expectedTitle") String expectedTitle,
            @Param("generatedTitle") String generatedTitle);

    int logicDelete(@Param("id") Long id, @Param("modifyTime") String modifyTime);

    int updateStatus(
            @Param("id") Long id,
            @Param("status") Integer status,
            @Param("modifyTime") String modifyTime);

    int updateStatusBySessionId(
            @Param("sessionId") String sessionId,
            @Param("status") Integer status,
            @Param("modifyTime") String modifyTime);
}
