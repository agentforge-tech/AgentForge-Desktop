package com.agentforge.backend.modules.channel.service;

import com.agentforge.backend.domain.common.pager.PageResult;
import com.agentforge.backend.modules.channel.domain.req.ChannelModelBatchSaveReq;
import com.agentforge.backend.modules.channel.domain.req.ChannelModelPageQueryReq;
import com.agentforge.backend.modules.channel.domain.req.ChannelModelUpsertReq;
import com.agentforge.backend.modules.channel.domain.vo.ChannelModelCandidatesVo;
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

    /** 拉取上游模型并过滤该渠道已配置的映射，返回可直接保存的候选（编码=上游名称）。 */
    ChannelModelCandidatesVo candidates(Long channelId);

    /** 批量保存渠道模型映射，按渠道 + 模型编码幂等写入，返回写入条数。 */
    int batchSave(ChannelModelBatchSaveReq req);
}
