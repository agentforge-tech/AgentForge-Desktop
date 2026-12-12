package com.agentforge.backend.sdk.client.impl;

import com.agentforge.backend.sdk.client.IAuthClient;
import com.agentforge.backend.sdk.domain.SdkResponse;
import com.agentforge.backend.sdk.domain.vo.LoginVo;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.web.client.RestTemplate;

import java.util.LinkedHashMap;
import java.util.Map;

public class AuthClient extends AbstractSdkClient implements IAuthClient {
    public AuthClient(String baseUrl, RestTemplate http) {
        super(baseUrl, http);
    }

    @Override
    public LoginVo login(String username, String password) {
        Map<String, String> body = new LinkedHashMap<String, String>();
        body.put("username", username);
        body.put("password", password);
        return exchange("/auth/login", HttpMethod.POST, body,
                new ParameterizedTypeReference<SdkResponse<LoginVo>>() {});
    }
}
