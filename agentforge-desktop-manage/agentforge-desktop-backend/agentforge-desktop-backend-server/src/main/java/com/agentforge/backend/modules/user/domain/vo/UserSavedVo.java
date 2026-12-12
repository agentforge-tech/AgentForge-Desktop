package com.agentforge.backend.modules.user.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

@Data
@Schema(description = "UserSavedVo")
public class UserSavedVo {
    private Long id;
    private String apiKey;
}
