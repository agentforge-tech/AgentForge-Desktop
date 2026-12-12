package com.agentforge.backend.sdk.client.impl;

import com.agentforge.backend.sdk.client.IModelClient;
import com.agentforge.backend.sdk.domain.SdkResponse;
import com.agentforge.backend.sdk.domain.vo.ModelProjectionListVo;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.web.client.RestTemplate;

public class ModelClient extends AbstractSdkClient implements IModelClient {
    public ModelClient(String baseUrl, RestTemplate http) {
        super(baseUrl, http);
    }

    @Override
    public ModelProjectionListVo models() {
        return exchange("/desktop/models", HttpMethod.GET, null,
                new ParameterizedTypeReference<SdkResponse<ModelProjectionListVo>>() {});
    }
}
