package com.agentforge.backend.sdk;

import com.agentforge.backend.sdk.client.IApiKeyClient;
import com.agentforge.backend.sdk.client.IAuthClient;
import com.agentforge.backend.sdk.client.ICreditClient;
import com.agentforge.backend.sdk.client.IModelClient;
import com.agentforge.backend.sdk.client.impl.ApiKeyClient;
import com.agentforge.backend.sdk.client.impl.AuthClient;
import com.agentforge.backend.sdk.client.impl.CreditClient;
import com.agentforge.backend.sdk.client.impl.ModelClient;
import com.agentforge.backend.sdk.interceptor.TokenInterceptor;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

/** 后台 SDK 客户端工厂：统一组装 baseUrl、JWT Token 与超时配置，按接口构建各客户端。 */
public class SdkClientFactory {
    private static final int DEFAULT_CONNECT_TIMEOUT = 10;
    private static final int DEFAULT_READ_TIMEOUT = 30;

    private final String baseUrl;
    private final String token;
    private final int connectTimeout;
    private final int readTimeout;
    private RestTemplate http;

    private SdkClientFactory(Builder builder) {
        baseUrl = builder.baseUrl;
        token = builder.token;
        connectTimeout = builder.connectTimeout;
        readTimeout = builder.readTimeout;
    }

    public <T> T build(Class<T> clientClass) {
        if (clientClass == IAuthClient.class)
            return clientClass.cast(new AuthClient(baseUrl, restTemplate()));
        if (clientClass == ICreditClient.class)
            return clientClass.cast(new CreditClient(baseUrl, restTemplate()));
        if (clientClass == IApiKeyClient.class)
            return clientClass.cast(new ApiKeyClient(baseUrl, restTemplate()));
        if (clientClass == IModelClient.class)
            return clientClass.cast(new ModelClient(baseUrl, restTemplate()));
        throw new IllegalArgumentException("不支持的客户端接口：" + clientClass.getName());
    }

    private synchronized RestTemplate restTemplate() {
        if (http == null) {
            SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(connectTimeout * 1000);
            factory.setReadTimeout(readTimeout * 1000);
            http = new RestTemplate(factory);
            if (token != null && !token.isEmpty()) {
                http.getInterceptors().add(new TokenInterceptor(token));
            }
        }
        return http;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private String baseUrl;
        private String token;
        private int connectTimeout = DEFAULT_CONNECT_TIMEOUT;
        private int readTimeout = DEFAULT_READ_TIMEOUT;

        public Builder baseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
            return this;
        }

        public Builder token(String token) {
            this.token = token;
            return this;
        }

        public Builder connectTimeout(int seconds) {
            this.connectTimeout = seconds;
            return this;
        }

        public Builder readTimeout(int seconds) {
            this.readTimeout = seconds;
            return this;
        }

        public SdkClientFactory buildFactory() {
            if (baseUrl == null || baseUrl.trim().isEmpty()) {
                throw new IllegalArgumentException("服务地址不能为空");
            }
            return new SdkClientFactory(this);
        }

        public <T> T build(Class<T> clientClass) {
            return buildFactory().build(clientClass);
        }
    }
}
