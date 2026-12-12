package com.agentforge.backend.sdk.client;

import com.agentforge.backend.sdk.domain.vo.ApiKeyResetVo;
import com.agentforge.backend.sdk.domain.vo.ApiKeyVo;

/** 桌面端用户 Key 客户端：/open/v1/desktop/api-key。 */
public interface IApiKeyClient {
    ApiKeyVo apiKeyInfo();

    ApiKeyResetVo resetApiKey();
}
