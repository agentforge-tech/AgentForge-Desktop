package com.agentforge.backend.modules.auth.domain.req;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

@Data
@Schema(description = "LoginReq")
public class LoginReq {
    private String username;
    private String password;
}
