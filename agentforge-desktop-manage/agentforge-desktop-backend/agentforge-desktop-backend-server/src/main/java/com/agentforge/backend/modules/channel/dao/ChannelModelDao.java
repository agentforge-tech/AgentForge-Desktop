package com.agentforge.backend.modules.channel.dao;

import com.agentforge.backend.domain.common.pager.PageQuery;
import com.agentforge.backend.modules.channel.domain.dto.ChannelModelPageQueryDto;
import com.agentforge.backend.modules.channel.domain.dto.ChannelModelDetailDto;
import com.agentforge.backend.modules.channel.domain.pojo.ChannelModelPojo;

import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface ChannelModelDao {
    int insert(ChannelModelPojo pojo);

    int updateById(ChannelModelPojo pojo);

    ChannelModelPojo selectById(@Param("id") Long id);

    int deleteById(@Param("id") Long id);

    Integer getPageCount(@Param("model") ChannelModelPageQueryDto model);

    List<ChannelModelDetailDto> selectPageList(PageQuery<ChannelModelPageQueryDto> query);

    int countByModelCode(@Param("modelCode") String modelCode);

    int countByChannelId(@Param("channelId") Long channelId);

    List<ChannelModelPojo> selectByModelCode(@Param("modelCode") String modelCode);

    /** 查询渠道下已配置的模型编码，用于拉取候选时过滤。 */
    List<String> selectModelCodesByChannelId(@Param("channelId") Long channelId);

    /** 按渠道 + 模型编码定位映射，用于批量保存时的幂等更新。 */
    ChannelModelPojo selectByChannelAndCode(
            @Param("channelId") Long channelId, @Param("modelCode") String modelCode);
}
