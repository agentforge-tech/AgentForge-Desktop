package com.agentforge.backend.modules.user.domain.req;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

@Data
@Schema(description = "ResetPasswordReq")
public class ResetPasswordReq {
    private String password;
}
