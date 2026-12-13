package com.agentforge.backend.modules.config.domain.req;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

@Data
@Schema(description = "SystemConfigUpdateReq")
public class SystemConfigUpdateReq {
    private String configKey;
    private String configValue;
}
