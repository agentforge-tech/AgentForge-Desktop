package com.agentforge.backend.modules.channel.service;

import com.agentforge.backend.domain.common.pager.PageResult;
import com.agentforge.backend.modules.channel.domain.req.ChannelChatTestReq;
import com.agentforge.backend.modules.channel.domain.req.ChannelPageQueryReq;
import com.agentforge.backend.modules.channel.domain.req.ChannelUpsertReq;
import com.agentforge.backend.modules.channel.domain.vo.ChannelChatTestVo;
import com.agentforge.backend.modules.channel.domain.vo.ChannelModelsVo;
import com.agentforge.backend.modules.channel.domain.vo.ChannelTestVo;
import com.agentforge.backend.modules.channel.domain.vo.ChannelVo;

import java.util.List;

/** 渠道管理服务，对外返回视图对象，持久化实体仅在实现内部使用。 */
public interface IChannelService {
    /** 分页查询渠道，同时返回关联名称供管理端展示。 */
    PageResult<List<ChannelVo>> page(ChannelPageQueryReq req);

    /** 新增或部分更新渠道，保存前校验关联关系及参数。 */
    ChannelVo save(ChannelUpsertReq req);

    /** 校验记录存在后删除渠道。 */
    void delete(Long id);

    /** 查询渠道详情，不返回内部持久化字段。 */
    ChannelVo get(Long id);

    /** 使用渠道凭据探测上游连通性，不调用计费流程，也不返回密钥。 */
    ChannelTestVo test(Long id);

    /** 拉取上游 /models 模型列表，供连接测试选择真实模型。 */
    ChannelModelsVo models(Long id);

    /** 使用指定上游模型发起一次真实 chat 调用，验证渠道是否可用。 */
    ChannelChatTestVo chatTest(Long id, ChannelChatTestReq req);
}
