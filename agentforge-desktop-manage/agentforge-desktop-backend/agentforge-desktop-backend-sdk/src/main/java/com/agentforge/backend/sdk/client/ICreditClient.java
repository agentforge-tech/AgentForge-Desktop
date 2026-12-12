package com.agentforge.backend.sdk.client;

import com.agentforge.backend.sdk.domain.vo.CreditVo;

/** 桌面端积分客户端：/open/v1/desktop/credit。 */
public interface ICreditClient {
    CreditVo credit();
}
