package com.agentforge.backend.modules.apikey.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

@Data
@Schema(description = "ApiKeyResetVo")
public class ApiKeyResetVo {
    private String apiKey;
}
