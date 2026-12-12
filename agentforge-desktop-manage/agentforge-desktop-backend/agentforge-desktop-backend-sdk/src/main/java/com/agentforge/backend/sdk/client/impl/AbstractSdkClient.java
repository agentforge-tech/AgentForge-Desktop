package com.agentforge.backend.sdk.client.impl;

import com.agentforge.backend.sdk.SdkException;
import com.agentforge.backend.sdk.decoder.SdkResponseDecoder;
import com.agentforge.backend.sdk.domain.SdkResponse;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

/** 客户端公共基座：/open/v1 前缀拼装、请求头、envelope 解包与异常归一。 */
abstract class AbstractSdkClient {
    private static final String OPEN_API_PREFIX = "/open/v1";

    protected final RestTemplate http;
    protected final String baseUrl;

    AbstractSdkClient(String baseUrl, RestTemplate http) {
        this.baseUrl = baseUrl;
        this.http = http;
    }

    protected <T> T exchange(String path, HttpMethod method, Object body,
            ParameterizedTypeReference<SdkResponse<T>> type) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        try {
            ResponseEntity<SdkResponse<T>> response = http.exchange(
                    baseUrl + OPEN_API_PREFIX + path, method, new HttpEntity<Object>(body, headers), type);
            return SdkResponseDecoder.unwrap(response.getBody());
        } catch (HttpStatusCodeException e) {
            throw new SdkException("平台请求失败（HTTP " + e.getRawStatusCode() + "）", e.getRawStatusCode());
        } catch (ResourceAccessException e) {
            throw new SdkException("无法连接模型管理平台，请检查后台地址或网络", null);
        }
    }
}
