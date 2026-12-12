package com.agentforge.backend.modules.gateway.store;

import com.agentforge.backend.modules.gateway.domain.dto.GatewayChannelDto;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayGroupDto;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayModelDto;

import java.util.List;

/** 模型业务访问后台配置与凭据的端口，由后台实现数据来源。 */
public interface IGatewayModelStore {
    GatewayModelDto findActive(String code);
    GatewayGroupDto group(Long groupId);
    List<GatewayChannelDto> routes(GatewayModelDto model);
    List<String> availableModelCodes();
    String decryptChannelKey(String cipher);
}
