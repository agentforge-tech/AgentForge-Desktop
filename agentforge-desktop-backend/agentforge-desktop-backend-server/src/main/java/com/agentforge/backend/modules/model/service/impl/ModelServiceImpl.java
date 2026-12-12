package com.agentforge.backend.modules.model.service.impl;

import static com.agentforge.backend.common.platform.BusinessSupport.*;

import com.agentforge.backend.common.platform.BusinessSupport;
import com.agentforge.backend.common.platform.PlatformException;
import com.agentforge.backend.domain.common.pager.PageQuery;
import com.agentforge.backend.domain.common.pager.PageResult;
import com.agentforge.backend.modules.channel.dao.ChannelDao;
import com.agentforge.backend.modules.channel.dao.ChannelModelDao;
import com.agentforge.backend.modules.channel.domain.dto.ChannelRouteDto;
import com.agentforge.backend.modules.group.dao.GroupDao;
import com.agentforge.backend.modules.group.domain.pojo.GroupPojo;
import com.agentforge.backend.modules.model.dao.ModelDao;
import com.agentforge.backend.modules.model.domain.dto.ModelPageQueryDto;
import com.agentforge.backend.modules.model.domain.pojo.ModelPojo;
import com.agentforge.backend.modules.model.domain.req.ModelPageQueryReq;
import com.agentforge.backend.modules.model.domain.req.ModelUpsertReq;
import com.agentforge.backend.modules.model.domain.vo.ModelProjectionListVo;
import com.agentforge.backend.modules.model.domain.vo.ModelProjectionVo;
import com.agentforge.backend.modules.model.domain.vo.ModelVo;
import com.agentforge.backend.modules.model.service.IModelService;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

@Service
public class ModelServiceImpl implements IModelService {

    private final ModelDao dao;
    private final GroupDao groups;
    private final ChannelModelDao mappings;
    private final ChannelDao channels;

    public ModelServiceImpl(
            ModelDao dao, GroupDao groups, ChannelModelDao mappings, ChannelDao channels) {
        this.dao = dao;
        this.groups = groups;
        this.mappings = mappings;
        this.channels = channels;
    }

    public PageResult<List<ModelVo>> page(ModelPageQueryReq req) {
        ModelPageQueryDto model = copy(req, ModelPageQueryDto.class);
        PageQuery<ModelPageQueryDto> query =
                BusinessSupport.page(req.getCurrentPage(), req.getPageSize(), model);
        int count = dao.getPageCount(model);
        List<ModelVo> result = new ArrayList<ModelVo>();
        if (count > 0) {
            for (ModelPojo p : dao.selectPageList(query)) {
                result.add(copy(p, ModelVo.class));
            }
        }
        return new PageResult<List<ModelVo>>(result, count, query);
    }

    public ModelPojo get(Long id) {
        ModelPojo p = dao.selectById(id);
        if (p == null || Objects.equals(p.getIsDeleted(), 1)) {
            throw PlatformException.bad("记录不存在");
        }
        return p;
    }

    @Transactional(rollbackFor = Exception.class)
    public ModelVo save(ModelUpsertReq req) {
        required(req, "参数不能为空");
        ModelPojo previous = req.getId() == null ? null : get(req.getId());
        ModelPojo p = previous == null ? new ModelPojo() : copy(previous, ModelPojo.class);
        copyNonNull(req, p);
        required(p.getGroupId(), "所属分组不能为空");
        GroupPojo group = groups.selectById(p.getGroupId());
        if (group == null || Objects.equals(group.getIsDeleted(), 1)) {
            throw PlatformException.bad("分组不存在");
        }
        required(p.getCode(), "模型编码不能为空");
        required(p.getDisplayName(), "展示名称不能为空");
        if (!p.getCode().matches("[a-zA-Z0-9._:/-]{1,100}")) {
            throw PlatformException.bad("模型编码无效");
        }
        for (BigDecimal n :
                Arrays.asList(
                        p.getInputPrice(),
                        p.getCachedInputPrice(),
                        p.getCacheCreationPrice(),
                        p.getOutputPrice(),
                        p.getCreditMultiplier(),
                        p.getCacheRatio())) {
            nonNegative(n);
        }
        if (p.getCacheRatio() != null && p.getCacheRatio().compareTo(BigDecimal.ONE) > 0) {
            throw PlatformException.bad("缓存系数必须位于 0~1");
        }
        if (previous != null
                && (!Objects.equals(previous.getCode(), p.getCode())
                        || !Objects.equals(previous.getGroupId(), p.getGroupId()))
                && mappings.countByModelCode(previous.getCode()) > 0) {
            throw PlatformException.bad("请先删除模型映射再修改编码或分组");
        }
        state(p.getStatus(), "ACTIVE", "DISABLED", "OFFLINE");
        if (previous == null) {
            dao.insert(p);
        } else {
            dao.updateById(p);
        }
        return copy(get(p.getId()), ModelVo.class);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        get(id);
        dao.deleteById(id);
    }

    public ModelPojo findActive(String code) {
        ModelPojo p = dao.selectByCode(code);
        if (p == null || !"ACTIVE".equals(p.getStatus())) {
            throw new PlatformException(403, "MODEL_OFFLINE", "模型不存在或已下架");
        }
        GroupPojo g = groups.selectById(p.getGroupId());
        if (g == null
                || Objects.equals(g.getIsDeleted(), 1)
                || !"ACTIVE".equals(g.getStatus())) {
            throw new PlatformException(403, "MODEL_OFFLINE", "模型分组已停用");
        }
        return p;
    }

    public List<ChannelRouteDto> routes(ModelPojo p) {
        return channels.selectRoutes(p.getGroupId(), p.getCode());
    }

    public ModelProjectionListVo projections() {
        List<ModelProjectionVo> result = new ArrayList<ModelProjectionVo>();
        for (ModelPojo p : dao.selectAvailable()) {
            ModelProjectionVo vo = new ModelProjectionVo();
            vo.setCode(p.getCode());
            vo.setDisplayName(p.getDisplayName());
            vo.setSupportsImage(Objects.equals(p.getSupportsImage(), 1));
            vo.setSupportsTool(Objects.equals(p.getSupportsTool(), 1));
            vo.setFree(Objects.equals(p.getFree(), 1));
            vo.setPriceLabel(
                    vo.getFree()
                            ? "免费"
                            : p.getCreditMultiplier().stripTrailingZeros().toPlainString() + "x");
            vo.setTags(
                    p.getTags() == null || p.getTags().trim().isEmpty()
                            ? Collections.<String>emptyList()
                            : Arrays.asList(p.getTags().split(",")));
            result.add(vo);
        }
        ModelProjectionListVo vo = new ModelProjectionListVo();
        vo.setModels(result);
        return vo;
    }
}
