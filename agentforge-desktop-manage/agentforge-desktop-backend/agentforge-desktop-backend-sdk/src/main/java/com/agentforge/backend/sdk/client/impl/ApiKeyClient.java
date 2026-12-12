package com.agentforge.backend.sdk.client.impl;

import com.agentforge.backend.sdk.client.IApiKeyClient;
import com.agentforge.backend.sdk.domain.SdkResponse;
import com.agentforge.backend.sdk.domain.vo.ApiKeyResetVo;
import com.agentforge.backend.sdk.domain.vo.ApiKeyVo;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.web.client.RestTemplate;

import java.util.Collections;

public class ApiKeyClient extends AbstractSdkClient implements IApiKeyClient {
    public ApiKeyClient(String baseUrl, RestTemplate http) {
        super(baseUrl, http);
    }

    @Override
    public ApiKeyVo apiKeyInfo() {
        return exchange("/desktop/api-key", HttpMethod.GET, null,
                new ParameterizedTypeReference<SdkResponse<ApiKeyVo>>() {});
    }

    @Override
    public ApiKeyResetVo resetApiKey() {
        return exchange("/desktop/api-key/reset", HttpMethod.POST, Collections.<String, String>emptyMap(),
                new ParameterizedTypeReference<SdkResponse<ApiKeyResetVo>>() {});
    }
}
