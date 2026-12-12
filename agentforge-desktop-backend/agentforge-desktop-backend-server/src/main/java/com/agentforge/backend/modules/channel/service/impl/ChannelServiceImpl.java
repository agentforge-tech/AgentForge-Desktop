package com.agentforge.backend.modules.channel.service.impl;

import static com.agentforge.backend.common.platform.BusinessSupport.*;

import com.agentforge.backend.common.platform.BusinessSupport;
import com.agentforge.backend.common.platform.PlatformException;
import com.agentforge.backend.common.platform.Secrets;
import com.agentforge.backend.common.platform.Values;
import com.agentforge.backend.domain.common.pager.PageQuery;
import com.agentforge.backend.domain.common.pager.PageResult;
import com.agentforge.backend.modules.channel.dao.ChannelDao;
import com.agentforge.backend.modules.channel.dao.ChannelModelDao;
import com.agentforge.backend.modules.channel.domain.dto.ChannelPageQueryDto;
import com.agentforge.backend.modules.channel.domain.pojo.ChannelPojo;
import com.agentforge.backend.modules.channel.domain.req.ChannelPageQueryReq;
import com.agentforge.backend.modules.channel.domain.req.ChannelUpsertReq;
import com.agentforge.backend.modules.channel.domain.vo.ChannelVo;
import com.agentforge.backend.modules.channel.service.IChannelService;
import com.agentforge.backend.modules.group.dao.GroupDao;
import com.agentforge.backend.modules.group.domain.pojo.GroupPojo;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Service
public class ChannelServiceImpl implements IChannelService {

    private final ChannelDao dao;
    private final GroupDao groups;
    private final ChannelModelDao mappings;
    private final Secrets secrets;

    public ChannelServiceImpl(
            ChannelDao dao, GroupDao groups, ChannelModelDao mappings, Secrets secrets) {
        this.dao = dao;
        this.groups = groups;
        this.mappings = mappings;
        this.secrets = secrets;
    }

    public PageResult<List<ChannelVo>> page(ChannelPageQueryReq req) {
        ChannelPageQueryDto model = copy(req, ChannelPageQueryDto.class);
        PageQuery<ChannelPageQueryDto> query =
                BusinessSupport.page(req.getCurrentPage(), req.getPageSize(), model);
        int count = dao.getPageCount(model);
        List<ChannelVo> result = new ArrayList<ChannelVo>();
        if (count > 0) {
            for (ChannelPojo p : dao.selectPageList(query)) {
                result.add(copy(p, ChannelVo.class));
            }
        }
        return new PageResult<List<ChannelVo>>(result, count, query);
    }

    public ChannelPojo get(Long id) {
        ChannelPojo p = dao.selectById(id);
        if (p == null || Objects.equals(p.getIsDeleted(), 1)) {
            throw PlatformException.bad("记录不存在");
        }
        return p;
    }

    @Transactional(rollbackFor = Exception.class)
    public ChannelVo save(ChannelUpsertReq req) {
        required(req, "参数不能为空");
        ChannelPojo previous = req.getId() == null ? null : get(req.getId());
        ChannelPojo p = previous == null ? new ChannelPojo() : copy(previous, ChannelPojo.class);
        copyNonNull(req, p);
        required(p.getGroupId(), "所属分组不能为空");
        GroupPojo group = groups.selectById(p.getGroupId());
        if (group == null || Objects.equals(group.getIsDeleted(), 1)) {
            throw PlatformException.bad("分组不存在");
        }
        required(p.getName(), "渠道名称不能为空");
        required(p.getProvider(), "厂商不能为空");
        required(p.getBaseUrl(), "渠道地址不能为空");
        Values.url(p.getBaseUrl());
        if (p.getProtocol() == null) {
            p.setProtocol("OPENAI");
        }
        state(p.getProtocol(), "OPENAI", "ANTHROPIC");
        if (p.getTimeoutMs() != null
                && (p.getTimeoutMs() < 1000 || p.getTimeoutMs() > 600000)) {
            throw PlatformException.bad("超时须为 1000~600000ms");
        }
        if (previous != null
                && !Objects.equals(previous.getGroupId(), p.getGroupId())
                && mappings.countByChannelId(p.getId()) > 0) {
            throw PlatformException.bad("请先删除渠道映射再修改分组");
        }
        if (req.getApiKey() != null && !req.getApiKey().trim().isEmpty()) {
            p.setApiKeyCipher(secrets.encrypt(req.getApiKey()));
        }
        if (p.getApiKeyCipher() == null) {
            throw PlatformException.bad("渠道密钥不能为空");
        }
        state(p.getStatus(), "ACTIVE", "DISABLED", "OFFLINE");
        if (previous == null) {
            dao.insert(p);
        } else {
            dao.updateById(p);
        }
        return copy(get(p.getId()), ChannelVo.class);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        get(id);
        dao.deleteById(id);
    }
}
