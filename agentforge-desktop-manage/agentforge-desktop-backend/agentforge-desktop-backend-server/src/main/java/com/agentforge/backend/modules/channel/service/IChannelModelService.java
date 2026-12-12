package com.agentforge.backend.modules.channel.service;

import com.agentforge.backend.domain.common.pager.PageResult;
import com.agentforge.backend.modules.channel.domain.req.ChannelModelPageQueryReq;
import com.agentforge.backend.modules.channel.domain.req.ChannelModelUpsertReq;
import com.agentforge.backend.modules.channel.domain.vo.ChannelModelVo;

import java.util.List;

/** 渠道模型映射管理服务，对外返回视图对象，持久化实体仅在实现内部使用。 */
public interface IChannelModelService {
    /** 分页查询渠道模型映射，同时返回关联名称供管理端展示。 */
    PageResult<List<ChannelModelVo>> page(ChannelModelPageQueryReq req);

    /** 新增或部分更新渠道模型映射，保存前校验关联关系及参数。 */
    ChannelModelVo save(ChannelModelUpsertReq req);

    /** 校验记录存在后删除渠道模型映射。 */
    void delete(Long id);

    /** 查询渠道模型映射详情，不返回内部持久化字段。 */
    ChannelModelVo get(Long id);
}
