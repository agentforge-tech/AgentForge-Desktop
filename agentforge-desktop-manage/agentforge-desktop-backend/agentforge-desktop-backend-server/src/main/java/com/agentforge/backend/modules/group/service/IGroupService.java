package com.agentforge.backend.modules.group.service;

import com.agentforge.backend.domain.common.pager.PageResult;
import com.agentforge.backend.modules.group.domain.req.GroupPageQueryReq;
import com.agentforge.backend.modules.group.domain.req.GroupUpsertReq;
import com.agentforge.backend.modules.group.domain.vo.GroupVo;

import java.util.List;

/** 模型分组管理接口，查询和保存均返回管理端视图。 */
public interface IGroupService {
    /** 分页查询分组及模型、渠道数量。 */
    PageResult<List<GroupVo>> page(GroupPageQueryReq req);

    /** 创建或部分更新分组，校验路由策略和状态。 */
    GroupVo save(GroupUpsertReq req);

    /** 软删除分组。 */
    void delete(Long id);

    /** 查询未删除分组的视图。 */
    GroupVo get(Long id);
}
