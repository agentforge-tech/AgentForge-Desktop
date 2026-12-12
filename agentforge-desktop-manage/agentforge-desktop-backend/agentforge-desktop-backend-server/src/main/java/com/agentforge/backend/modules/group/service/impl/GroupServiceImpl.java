package com.agentforge.backend.modules.group.service.impl;

import static com.agentforge.backend.common.platform.BusinessSupport.copy;
import static com.agentforge.backend.common.platform.BusinessSupport.copyNonNull;
import static com.agentforge.backend.common.platform.BusinessSupport.required;
import static com.agentforge.backend.common.platform.BusinessSupport.state;

import com.agentforge.backend.common.platform.BusinessSupport;
import com.agentforge.backend.common.platform.PlatformException;
import com.agentforge.backend.domain.common.pager.PageQuery;
import com.agentforge.backend.domain.common.pager.PageResult;
import com.agentforge.backend.modules.group.dao.GroupDao;
import com.agentforge.backend.modules.group.domain.dto.GroupDetailDto;
import com.agentforge.backend.modules.group.domain.dto.GroupPageQueryDto;
import com.agentforge.backend.modules.group.domain.pojo.GroupPojo;
import com.agentforge.backend.modules.group.domain.req.GroupPageQueryReq;
import com.agentforge.backend.modules.group.domain.req.GroupUpsertReq;
import com.agentforge.backend.modules.group.domain.vo.GroupVo;
import com.agentforge.backend.modules.group.service.IGroupService;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import javax.annotation.Resource;

/** 模型分组管理：维护路由策略、上下架状态和管理端分组视图。 */
@Service
public class GroupServiceImpl implements IGroupService {

    @Resource
    private GroupDao groupDao;

    /** 分页查询分组，带出组内模型数和渠道数。 */
    @Override
    public PageResult<List<GroupVo>> page(GroupPageQueryReq req) {
        GroupPageQueryDto filter = copy(req, GroupPageQueryDto.class);
        PageQuery<GroupPageQueryDto> query =
                BusinessSupport.page(req.getCurrentPage(), req.getPageSize(), filter);
        int count = groupDao.getPageCount(filter);
        List<GroupVo> result = new ArrayList<GroupVo>();
        if (count > 0) {
            for (GroupDetailDto group : groupDao.selectPageList(query)) {
                result.add(copy(group, GroupVo.class));
            }
        }
        return new PageResult<List<GroupVo>>(result, count, query);
    }

    /** 返回分组视图，不向调用方暴露持久化实体。 */
    @Override
    public GroupVo get(Long id) {
        return copy(requireGroup(id), GroupVo.class);
    }

    /** 仅在实现内部读取实体，统一检查软删除状态。 */
    private GroupPojo requireGroup(Long id) {
        GroupPojo group = groupDao.selectById(id);
        if (group == null || Objects.equals(group.getIsDeleted(), 1)) {
            throw PlatformException.bad("记录不存在");
        }
        return group;
    }

    /** 合并部分更新字段，校验优先级或轮询策略后保存。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public GroupVo save(GroupUpsertReq req) {
        required(req, "参数不能为空");
        GroupPojo previous = req.getId() == null ? null : requireGroup(req.getId());
        GroupPojo group = previous == null ? new GroupPojo() : copy(previous, GroupPojo.class);
        copyNonNull(req, group);
        required(group.getName(), "分组名称不能为空");
        if (group.getStrategy() != null
                && !Objects.equals(group.getStrategy(), 1)
                && !Objects.equals(group.getStrategy(), 2)) {
            throw PlatformException.bad("只支持优先级或轮询策略");
        }
        state(group.getStatus(), "ACTIVE", "DISABLED", "OFFLINE");
        if (previous == null) {
            groupDao.insert(group);
        } else {
            groupDao.updateById(group);
        }
        return get(group.getId());
    }

    /** 软删除分组，后续模型可用性校验会拒绝该分组。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        requireGroup(id);
        groupDao.deleteById(id);
    }
}
