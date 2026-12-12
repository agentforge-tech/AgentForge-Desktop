package com.agentforge.backend.modules.gateway.service;

import com.agentforge.backend.modules.gateway.domain.dto.GatewayChannelDto;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayGroupDto;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayModelDto;

import java.util.List;

/** 网关访问后台模型配置的最小契约，实现在 backend-model 中，后台仅提供数据访问适配。 */
public interface IGatewayModelService {
    /** 校验模型及分组已启用，返回路由和计费所需配置。 */
    GatewayModelDto findActive(String code);

    /** 查询分组的路由策略。 */
    GatewayGroupDto group(Long groupId);

    /** 查询模型当前可用的候选渠道。 */
    List<GatewayChannelDto> routes(GatewayModelDto model);

    /** 查询可下发的公开模型编码，不返回后台管理字段。 */
    List<String> availableModelCodes();

    /** 服务端内部解密渠道凭据，不向客户端提供此能力。 */
    String decryptChannelKey(String cipher);
}
