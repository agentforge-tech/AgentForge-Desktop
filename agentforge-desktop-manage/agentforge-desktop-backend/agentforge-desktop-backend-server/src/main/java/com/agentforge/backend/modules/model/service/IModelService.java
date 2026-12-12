package com.agentforge.backend.modules.model.service;

import com.agentforge.backend.domain.common.pager.PageResult;
import com.agentforge.backend.modules.channel.domain.dto.ChannelRouteDto;
import com.agentforge.backend.modules.model.domain.req.ModelCopyReq;
import com.agentforge.backend.modules.model.domain.req.ModelPageQueryReq;
import com.agentforge.backend.modules.model.domain.req.ModelUpsertReq;
import com.agentforge.backend.modules.model.domain.vo.ModelCopyVo;
import com.agentforge.backend.modules.model.domain.vo.ModelProjectionListVo;
import com.agentforge.backend.modules.model.domain.vo.ModelVo;

import java.util.List;

/** 内置模型管理与网关路由配置查询接口。 */
public interface IModelService {
    /** 分页查询模型与所属分组名称。 */
    PageResult<List<ModelVo>> page(ModelPageQueryReq req);

    /** 创建或部分更新模型，校验价格、倍率和映射约束。 */
    ModelVo save(ModelUpsertReq req);

    /** 软删除模型。 */
    void delete(Long id);

    /** 查询管理端模型详情。 */
    ModelVo get(Long id);

    /** 校验模型及分组已启用，返回网关路由和计费需要的配置视图。 */
    ModelVo findActive(String code);

    /** 返回该模型的启用渠道路由；DTO 含渠道凭据，仅供服务端内部调用。 */
    List<ChannelRouteDto> routes(ModelVo model);

    /** 返回客户端可见的脱敏模型投影，不包含上游地址和密钥。 */
    ModelProjectionListVo projections();

    /** 同组复制模型及全部渠道映射；默认编码为源编码-copy，冲突时递增后缀。 */
    ModelCopyVo copyModel(Long id, ModelCopyReq req);
}
