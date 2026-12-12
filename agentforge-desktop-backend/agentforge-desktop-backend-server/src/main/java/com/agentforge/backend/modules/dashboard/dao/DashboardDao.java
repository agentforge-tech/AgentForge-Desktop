package com.agentforge.backend.modules.dashboard.dao;
import java.util.List;import org.apache.ibatis.annotations.Param;import com.agentforge.backend.modules.usage.domain.dto.UsageQueryDto;import com.agentforge.backend.modules.dashboard.domain.dto.UsageAggregateDto;
public interface DashboardDao { List<UsageAggregateDto> aggregate(@Param("model") UsageQueryDto model,@Param("dimension") String dimension); }
