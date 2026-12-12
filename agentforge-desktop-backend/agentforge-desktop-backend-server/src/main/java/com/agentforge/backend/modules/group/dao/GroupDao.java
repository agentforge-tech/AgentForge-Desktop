package com.agentforge.backend.modules.group.dao;
import com.agentforge.backend.modules.group.domain.pojo.GroupPojo;import com.agentforge.backend.modules.group.domain.dto.GroupPageQueryDto;import org.apache.ibatis.annotations.Param;import java.util.List;import java.math.BigDecimal;import com.agentforge.backend.domain.common.pager.PageQuery;
public interface GroupDao {
int insert(GroupPojo pojo);int updateById(GroupPojo pojo);GroupPojo selectById(@Param("id") Long id); int deleteById(@Param("id") Long id);Integer getPageCount(@Param("model") GroupPageQueryDto model); List<GroupPojo> selectPageList(PageQuery<GroupPageQueryDto> query);
}