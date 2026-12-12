package com.agentforge.backend.modules.group.dao;

import com.agentforge.backend.domain.common.pager.PageQuery;
import com.agentforge.backend.modules.group.domain.dto.GroupPageQueryDto;
import com.agentforge.backend.modules.group.domain.dto.GroupDetailDto;
import com.agentforge.backend.modules.group.domain.pojo.GroupPojo;

import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface GroupDao {
    int insert(GroupPojo pojo);

    int updateById(GroupPojo pojo);

    GroupPojo selectById(@Param("id") Long id);

    int deleteById(@Param("id") Long id);

    Integer getPageCount(@Param("model") GroupPageQueryDto model);

    List<GroupDetailDto> selectPageList(PageQuery<GroupPageQueryDto> query);
}
