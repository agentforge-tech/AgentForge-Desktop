package com.agentforge.backend.modules.auth.domain.vo;

import com.agentforge.backend.modules.user.domain.vo.UserVo;
import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

@Data
@Schema(description = "LoginVo")
public class LoginVo {
    private String token;
    private Integer expiresIn;
    private UserVo user;
}
