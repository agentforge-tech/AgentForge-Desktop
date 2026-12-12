package com.agentforge.backend.modules.gateway.store;

import static com.agentforge.backend.common.platform.BusinessSupport.copy;

import com.agentforge.backend.common.platform.Secrets;
import com.agentforge.backend.modules.channel.domain.dto.ChannelRouteDto;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayChannelDto;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayGroupDto;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayModelDto;
import com.agentforge.backend.modules.group.service.IGroupService;
import com.agentforge.backend.modules.model.domain.vo.ModelProjectionVo;
import com.agentforge.backend.modules.model.domain.vo.ModelVo;
import com.agentforge.backend.modules.model.service.IModelService;

import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Resource;

/** 后台配置数据源适配：转换管理对象，并提供受控的渠道凭据访问。 */
@Repository
public class GatewayModelStoreImpl implements IGatewayModelStore {
    @Resource
    private IModelService modelService;

    @Resource
    private IGroupService groupService;

    @Resource
    private Secrets secrets;

    @Override
    public GatewayModelDto findActive(String code) {
        return copy(modelService.findActive(code), GatewayModelDto.class);
    }

    @Override
    public GatewayGroupDto group(Long groupId) {
        return copy(groupService.get(groupId), GatewayGroupDto.class);
    }

    @Override
    public List<GatewayChannelDto> routes(GatewayModelDto model) {
        ModelVo modelConfig = copy(model, ModelVo.class);
        List<GatewayChannelDto> routes = new ArrayList<GatewayChannelDto>();
        for (ChannelRouteDto route : modelService.routes(modelConfig)) {
            routes.add(copy(route, GatewayChannelDto.class));
        }
        return routes;
    }

    @Override
    public List<String> availableModelCodes() {
        List<String> codes = new ArrayList<String>();
        for (ModelProjectionVo model : modelService.projections().getModels()) {
            codes.add(model.getCode());
        }
        return codes;
    }

    @Override
    public String decryptChannelKey(String cipher) {
        return secrets.decrypt(cipher);
    }
}
