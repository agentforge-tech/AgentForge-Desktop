package com.agentforge.backend.modules.usage.dao;

import com.agentforge.backend.domain.common.pager.PageQuery;
import com.agentforge.backend.modules.usage.domain.dto.UsageQueryDto;
import com.agentforge.backend.modules.usage.domain.pojo.UsageLogPojo;

import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface UsageLogDao {
    int insert(UsageLogPojo pojo);

    int updateById(UsageLogPojo pojo);

    UsageLogPojo selectById(@Param("id") Long id);

    int deleteById(@Param("id") Long id);

    Integer getPageCount(@Param("model") UsageQueryDto model);

    List<com.agentforge.backend.modules.usage.domain.dto.UsageDetailDto> selectPageList(
            PageQuery<UsageQueryDto> query);

    UsageLogPojo selectByRequestId(@Param("requestId") String requestId);

    Long sumTokensByUserId(@Param("userId") Long userId);
}
