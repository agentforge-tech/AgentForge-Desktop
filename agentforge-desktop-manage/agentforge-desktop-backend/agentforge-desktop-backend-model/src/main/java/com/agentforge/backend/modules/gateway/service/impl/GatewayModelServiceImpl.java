package com.agentforge.backend.modules.gateway.service.impl;

import com.agentforge.backend.modules.gateway.domain.dto.GatewayChannelDto;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayGroupDto;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayModelDto;
import com.agentforge.backend.modules.gateway.service.IGatewayModelService;
import com.agentforge.backend.modules.gateway.store.IGatewayModelStore;

import org.springframework.stereotype.Service;

import java.util.List;

import javax.annotation.Resource;

/** 模型路由业务入口，依赖配置数据端口，不依赖后台启动模块。 */
@Service
public class GatewayModelServiceImpl implements IGatewayModelService {
    @Resource
    private IGatewayModelStore modelStore;

    @Override
    public GatewayModelDto findActive(String code) {
        return modelStore.findActive(code);
    }

    @Override
    public GatewayGroupDto group(Long groupId) {
        return modelStore.group(groupId);
    }

    @Override
    public List<GatewayChannelDto> routes(GatewayModelDto model) {
        return modelStore.routes(model);
    }

    @Override
    public List<String> availableModelCodes() {
        return modelStore.availableModelCodes();
    }

    @Override
    public String decryptChannelKey(String cipher) {
        return modelStore.decryptChannelKey(cipher);
    }
}
