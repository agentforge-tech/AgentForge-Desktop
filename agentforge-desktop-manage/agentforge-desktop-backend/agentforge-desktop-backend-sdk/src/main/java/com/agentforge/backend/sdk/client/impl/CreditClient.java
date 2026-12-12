package com.agentforge.backend.sdk.client.impl;

import com.agentforge.backend.sdk.client.ICreditClient;
import com.agentforge.backend.sdk.domain.SdkResponse;
import com.agentforge.backend.sdk.domain.vo.CreditVo;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.web.client.RestTemplate;

public class CreditClient extends AbstractSdkClient implements ICreditClient {
    public CreditClient(String baseUrl, RestTemplate http) {
        super(baseUrl, http);
    }

    @Override
    public CreditVo credit() {
        return exchange("/desktop/credit", HttpMethod.GET, null,
                new ParameterizedTypeReference<SdkResponse<CreditVo>>() {});
    }
}
