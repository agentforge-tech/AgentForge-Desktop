package com.agentforge.backend.modules.group.service.impl;

import static com.agentforge.backend.common.platform.BusinessSupport.*;

import com.agentforge.backend.common.platform.BusinessSupport;
import com.agentforge.backend.common.platform.PlatformException;
import com.agentforge.backend.domain.common.pager.PageQuery;
import com.agentforge.backend.domain.common.pager.PageResult;
import com.agentforge.backend.modules.group.dao.GroupDao;
import com.agentforge.backend.modules.group.domain.dto.GroupPageQueryDto;
import com.agentforge.backend.modules.group.domain.pojo.GroupPojo;
import com.agentforge.backend.modules.group.domain.req.GroupPageQueryReq;
import com.agentforge.backend.modules.group.domain.req.GroupUpsertReq;
import com.agentforge.backend.modules.group.domain.vo.GroupVo;
import com.agentforge.backend.modules.group.service.IGroupService;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

@Service
public class GroupServiceImpl implements IGroupService {

    private final GroupDao dao;

    public GroupServiceImpl(GroupDao dao) {
        this.dao = dao;
    }

    public PageResult<List<GroupVo>> page(GroupPageQueryReq req) {
        GroupPageQueryDto model = copy(req, GroupPageQueryDto.class);
        PageQuery<GroupPageQueryDto> query =
                BusinessSupport.page(req.getCurrentPage(), req.getPageSize(), model);
        int count = dao.getPageCount(model);
        List<GroupVo> result = new ArrayList<GroupVo>();
        if (count > 0) {
            for (GroupPojo p : dao.selectPageList(query)) {
                result.add(copy(p, GroupVo.class));
            }
        }
        return new PageResult<List<GroupVo>>(result, count, query);
    }

    public GroupPojo get(Long id) {
        GroupPojo p = dao.selectById(id);
        if (p == null || Objects.equals(p.getIsDeleted(), 1)) {
            throw PlatformException.bad("记录不存在");
        }
        return p;
    }

    @Transactional(rollbackFor = Exception.class)
    public GroupVo save(GroupUpsertReq req) {
        required(req, "参数不能为空");
        GroupPojo previous = req.getId() == null ? null : get(req.getId());
        GroupPojo p = previous == null ? new GroupPojo() : copy(previous, GroupPojo.class);
        copyNonNull(req, p);
        required(p.getName(), "分组名称不能为空");
        if (p.getStrategy() != null
                && !new HashSet<Integer>(Arrays.asList(1, 2)).contains(p.getStrategy())) {
            throw PlatformException.bad("只支持优先级或轮询策略");
        }
        state(p.getStatus(), "ACTIVE", "DISABLED", "OFFLINE");
        if (previous == null) {
            dao.insert(p);
        } else {
            dao.updateById(p);
        }
        return copy(get(p.getId()), GroupVo.class);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        get(id);
        dao.deleteById(id);
    }
}
