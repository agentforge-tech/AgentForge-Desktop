package com.agentforge.backend.sdk.client;

import com.agentforge.backend.sdk.domain.vo.LoginVo;

/** 后台认证客户端：/open/v1/auth。 */
public interface IAuthClient {
    LoginVo login(String username, String password);
}
