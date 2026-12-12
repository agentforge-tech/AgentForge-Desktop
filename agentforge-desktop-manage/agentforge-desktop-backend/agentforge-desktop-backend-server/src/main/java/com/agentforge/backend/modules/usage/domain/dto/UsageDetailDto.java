package com.agentforge.backend.modules.usage.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

@Data
@Schema(description = "UsageDetailDto")
public class UsageDetailDto extends com.agentforge.backend.modules.usage.domain.pojo.UsageLogPojo {
    private String username;
    private String channelName;
}
