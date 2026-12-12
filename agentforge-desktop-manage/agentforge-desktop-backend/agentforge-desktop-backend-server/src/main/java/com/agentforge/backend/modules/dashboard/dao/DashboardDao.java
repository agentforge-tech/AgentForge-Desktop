package com.agentforge.backend.modules.dashboard.dao;

import com.agentforge.backend.modules.dashboard.domain.dto.UsageAggregateDto;
import com.agentforge.backend.modules.usage.domain.dto.UsageQueryDto;

import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface DashboardDao {
    List<UsageAggregateDto> aggregate(
            @Param("model") UsageQueryDto model, @Param("dimension") String dimension);
}
