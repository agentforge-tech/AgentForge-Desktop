package com.agentforge.backend.modules.channel.service.impl;

import static com.agentforge.backend.common.platform.BusinessSupport.copy;
import static com.agentforge.backend.common.platform.BusinessSupport.copyNonNull;
import static com.agentforge.backend.common.platform.BusinessSupport.required;

import com.agentforge.backend.common.platform.BusinessSupport;
import com.agentforge.backend.common.platform.PlatformException;
import com.agentforge.backend.domain.common.pager.PageQuery;
import com.agentforge.backend.domain.common.pager.PageResult;
import com.agentforge.backend.modules.channel.dao.ChannelDao;
import com.agentforge.backend.modules.channel.dao.ChannelModelDao;
import com.agentforge.backend.modules.channel.domain.dto.ChannelModelPageQueryDto;
import com.agentforge.backend.modules.channel.domain.dto.ChannelModelDetailDto;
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
import java.util.List;
import java.util.Objects;

import javax.annotation.Resource;

/** 渠道模型映射管理：将平台模型编码映射为同分组渠道的上游模型名。 */
@Service
public class ChannelModelServiceImpl implements IChannelModelService {

    @Resource
    private ChannelModelDao channelModelDao;

    @Resource
    private ChannelDao channelDao;

    @Resource
    private ModelDao modelDao;

    /** 分页返回映射关系与渠道名称。 */
    @Override
    public PageResult<List<ChannelModelVo>> page(ChannelModelPageQueryReq req) {
        ChannelModelPageQueryDto model = copy(req, ChannelModelPageQueryDto.class);
        PageQuery<ChannelModelPageQueryDto> query =
                BusinessSupport.page(req.getCurrentPage(), req.getPageSize(), model);
        int count = channelModelDao.getPageCount(model);
        List<ChannelModelVo> result = new ArrayList<ChannelModelVo>();
        if (count > 0) {
            for (ChannelModelDetailDto mapping : channelModelDao.selectPageList(query)) {
                result.add(copy(mapping, ChannelModelVo.class));
            }
        }
        return new PageResult<List<ChannelModelVo>>(result, count, query);
    }

    @Override
    public ChannelModelVo get(Long id) {
        return copy(requireMapping(id), ChannelModelVo.class);
    }

    /** 内部读取映射实体，不存在时统一拒绝后续更新或删除。 */
    private ChannelModelPojo requireMapping(Long id) {
        ChannelModelPojo mapping = channelModelDao.selectById(id);
        if (mapping == null) {
            throw PlatformException.bad("记录不存在");
        }
        return mapping;
    }

    /** 保存渠道模型编码和真实上游编码，并校验平台模型与渠道的分组一致。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ChannelModelVo save(ChannelModelUpsertReq req) {
        required(req, "参数不能为空");
        ChannelModelPojo previous = req.getId() == null ? null : requireMapping(req.getId());
        ChannelModelPojo mapping =
                previous == null ? new ChannelModelPojo() : copy(previous, ChannelModelPojo.class);
        copyNonNull(req, mapping);
        required(mapping.getChannelId(), "渠道不能为空");
        required(mapping.getModelCode(), "模型编码不能为空");
        required(mapping.getUpstreamModelName(), "上游模型编码不能为空");
        String code = mapping.getModelCode().trim();
        String upstreamCode = mapping.getUpstreamModelName().trim();
        if (code.length() > 100 || upstreamCode.length() > 100) {
            throw PlatformException.bad("模型编码和上游模型编码最多 100 个字符");
        }
        mapping.setModelCode(code);
        mapping.setUpstreamModelName(upstreamCode);
        ChannelPojo channel = channelDao.selectById(mapping.getChannelId());
        if (channel == null || Objects.equals(channel.getIsDeleted(), 1)) {
            throw PlatformException.bad("渠道不存在");
        }
        if (mapping.getEnabled() != null
                && !Objects.equals(mapping.getEnabled(), 0)
                && !Objects.equals(mapping.getEnabled(), 1)) {
            throw PlatformException.bad("启用标记无效");
        }
        if (previous == null) {
            channelModelDao.insert(mapping);
        } else {
            channelModelDao.updateById(mapping);
        }
        return get(mapping.getId());
    }

    /** 硬删除映射后，该渠道不再参与此模型的路由。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        requireMapping(id);
        channelModelDao.deleteById(id);
    }
}
