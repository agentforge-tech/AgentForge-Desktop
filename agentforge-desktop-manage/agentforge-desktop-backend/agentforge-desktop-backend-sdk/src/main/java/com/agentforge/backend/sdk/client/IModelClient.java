package com.agentforge.backend.sdk.client;

import com.agentforge.backend.sdk.domain.vo.ModelProjectionListVo;

/** 桌面端内置模型客户端：/open/v1/desktop/models。 */
public interface IModelClient {
    ModelProjectionListVo models();
}
