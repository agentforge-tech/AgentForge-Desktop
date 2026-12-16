package cloud.changlu.agentforge.desktop.modules.workspace.dao;

import cloud.changlu.agentforge.desktop.modules.workspace.domain.WorkspacePojo;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * {@code ai_workspace} 的数据访问，SQL 见 {@code sqlMapper/workspace/WorkspaceMapper.xml}。
 */
@Mapper
public interface WorkspaceMapper {

    int insert(WorkspacePojo pojo);

    WorkspacePojo selectById(@Param("id") Long id);

    WorkspacePojo selectByFolderPath(@Param("folderPath") String folderPath);

    List<WorkspacePojo> selectList();

    int updateStatus(
            @Param("id") Long id,
            @Param("status") Integer status,
            @Param("modifyTime") String modifyTime);

    int updateName(
            @Param("id") Long id,
            @Param("name") String name,
            @Param("modifyTime") String modifyTime);
}
