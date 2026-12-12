package com.agentforge.backend.modules.channel.service.impl;

import static com.agentforge.backend.common.platform.BusinessSupport.*;

import com.agentforge.backend.common.platform.BusinessSupport;
import com.agentforge.backend.common.platform.PlatformException;
import com.agentforge.backend.domain.common.pager.PageQuery;
import com.agentforge.backend.domain.common.pager.PageResult;
import com.agentforge.backend.modules.channel.dao.ChannelDao;
import com.agentforge.backend.modules.channel.dao.ChannelModelDao;
import com.agentforge.backend.modules.channel.domain.dto.ChannelModelPageQueryDto;
import com.agentforge.backend.modules.channel.domain.pojo.ChannelModelPojo;
import com.agentforge.backend.modules.channel.domain.pojo.ChannelPojo;
import com.agentforge.backend.modules.channel.domain.req.ChannelModelPageQueryReq;
import com.agentforge.backend.modules.channel.domain.req.ChannelModelUpsertReq;
import com.agentforge.backend.modules.channel.domain.vo.ChannelModelVo;
import com.agentforge.backend.modules.channel.service.IChannelModelService;
import com.agentforge.backend.modules.model.dao.ModelDao;
import com.agentforge.backend.modules.model.domain.pojo.ModelPojo;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

@Service
public class ChannelModelServiceImpl implements IChannelModelService {

    private final ChannelModelDao dao;
    private final ChannelDao channels;
    private final ModelDao models;

    public ChannelModelServiceImpl(ChannelModelDao dao, ChannelDao channels, ModelDao models) {
        this.dao = dao;
        this.channels = channels;
        this.models = models;
    }

    public PageResult<List<ChannelModelVo>> page(ChannelModelPageQueryReq req) {
        ChannelModelPageQueryDto model = copy(req, ChannelModelPageQueryDto.class);
        PageQuery<ChannelModelPageQueryDto> query =
                BusinessSupport.page(req.getCurrentPage(), req.getPageSize(), model);
        int count = dao.getPageCount(model);
        List<ChannelModelVo> result = new ArrayList<ChannelModelVo>();
        if (count > 0) {
            for (ChannelModelPojo p : dao.selectPageList(query)) {
                result.add(copy(p, ChannelModelVo.class));
            }
        }
        return new PageResult<List<ChannelModelVo>>(result, count, query);
    }

    public ChannelModelPojo get(Long id) {
        ChannelModelPojo p = dao.selectById(id);
        if (p == null) {
            throw PlatformException.bad("记录不存在");
        }
        return p;
    }

    @Transactional(rollbackFor = Exception.class)
    public ChannelModelVo save(ChannelModelUpsertReq req) {
        required(req, "参数不能为空");
        ChannelModelPojo previous = req.getId() == null ? null : get(req.getId());
        ChannelModelPojo p =
                previous == null ? new ChannelModelPojo() : copy(previous, ChannelModelPojo.class);
        copyNonNull(req, p);
        required(p.getChannelId(), "渠道不能为空");
        required(p.getModelCode(), "模型编码不能为空");
        required(p.getUpstreamModelName(), "上游模型名不能为空");
        ChannelPojo c = channels.selectById(p.getChannelId());
        ModelPojo m = models.selectByCode(p.getModelCode());
        if (c == null
                || m == null
                || Objects.equals(c.getIsDeleted(), 1)
                || !Objects.equals(c.getGroupId(), m.getGroupId())) {
            throw PlatformException.bad("渠道和模型必须属于同一分组");
        }
        if (p.getEnabled() != null
                && !new HashSet<Integer>(Arrays.asList(0, 1)).contains(p.getEnabled())) {
            throw PlatformException.bad("启用标记无效");
        }
        if (previous == null) {
            dao.insert(p);
        } else {
            dao.updateById(p);
        }
        return copy(get(p.getId()), ChannelModelVo.class);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        get(id);
        dao.deleteById(id);
    }
}
