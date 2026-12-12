package com.agentforge.backend.modules.channel.dao;

import com.agentforge.backend.domain.common.pager.PageQuery;
import com.agentforge.backend.modules.channel.domain.dto.ChannelPageQueryDto;
import com.agentforge.backend.modules.channel.domain.dto.ChannelDetailDto;
import com.agentforge.backend.modules.channel.domain.pojo.ChannelPojo;

import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface ChannelDao {
    int insert(ChannelPojo pojo);

    int updateById(ChannelPojo pojo);

    ChannelPojo selectById(@Param("id") Long id);

    int deleteById(@Param("id") Long id);

    Integer getPageCount(@Param("model") ChannelPageQueryDto model);

    List<ChannelDetailDto> selectPageList(PageQuery<ChannelPageQueryDto> query);

    List<com.agentforge.backend.modules.channel.domain.dto.ChannelRouteDto> selectRoutes(
            @Param("groupId") Long groupId, @Param("modelCode") String modelCode);
}
