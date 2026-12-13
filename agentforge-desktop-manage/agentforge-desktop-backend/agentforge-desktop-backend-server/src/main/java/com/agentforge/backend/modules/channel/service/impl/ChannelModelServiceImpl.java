package com.agentforge.backend.modules.channel.service.impl;

import static com.agentforge.backend.common.platform.BusinessSupport.copy;
import static com.agentforge.backend.common.platform.BusinessSupport.copyNonNull;
import static com.agentforge.backend.common.platform.BusinessSupport.required;

import com.agentforge.backend.common.platform.BusinessSupport;
import com.agentforge.backend.common.platform.PlatformException;
import com.agentforge.backend.common.platform.Secrets;
import com.agentforge.backend.domain.common.pager.PageQuery;
import com.agentforge.backend.domain.common.pager.PageResult;
import com.agentforge.backend.modules.channel.dao.ChannelDao;
import com.agentforge.backend.modules.channel.dao.ChannelModelDao;
import com.agentforge.backend.modules.channel.domain.dto.ChannelModelPageQueryDto;
import com.agentforge.backend.modules.channel.domain.dto.ChannelModelDetailDto;
import com.agentforge.backend.modules.channel.domain.pojo.ChannelModelPojo;
import com.agentforge.backend.modules.channel.domain.pojo.ChannelPojo;
import com.agentforge.backend.modules.channel.domain.req.ChannelModelBatchSaveReq;
import com.agentforge.backend.modules.channel.domain.req.ChannelModelPageQueryReq;
import com.agentforge.backend.modules.channel.domain.req.ChannelModelUpsertReq;
import com.agentforge.backend.modules.channel.domain.vo.ChannelModelCandidateVo;
import com.agentforge.backend.modules.channel.domain.vo.ChannelModelCandidatesVo;
import com.agentforge.backend.modules.channel.domain.vo.ChannelModelVo;
import com.agentforge.backend.modules.channel.service.IChannelModelService;
import com.agentforge.backend.modules.gateway.util.UpstreamUtil;
import com.agentforge.backend.modules.model.dao.ModelDao;
import com.agentforge.backend.modules.model.domain.pojo.ModelPojo;
import com.agentforge.backend.utils.HttpUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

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

    @Resource
    private Secrets secrets;

    @Resource
    private ObjectMapper json;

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

    /** 拉取上游 /models，过滤该渠道已配置的模型编码，候选编码与上游真实名保持一致。 */
    @Override
    public ChannelModelCandidatesVo candidates(Long channelId) {
        ChannelModelCandidatesVo result = new ChannelModelCandidatesVo();
        ChannelPojo channel = channelDao.selectById(channelId);
        if (channel == null || Objects.equals(channel.getIsDeleted(), 1)) {
            result.setSuccess(false);
            result.setMessage("渠道不存在");
            return result;
        }
        Set<String> configured = new HashSet<String>(
                channelModelDao.selectModelCodesByChannelId(channelId));
        try {
            Map<String, String> headers =
                    UpstreamUtil.authHeaders(
                            channel.getProtocol(), secrets.decrypt(channel.getApiKeyCipher()));
            HttpUtil.HttpResult response =
                    HttpUtil.get(UpstreamUtil.apiRoot(channel.getBaseUrl()) + "/models", headers);
            InputStream body = response.body;
            try {
                String text = read(body);
                result.setHttpStatus(response.status);
                if (response.status < 200 || response.status >= 300) {
                    result.setSuccess(false);
                    result.setMessage("上游返回 HTTP " + response.status + "：" + brief(text));
                    return result;
                }
                JsonNode root = json.readTree(text);
                JsonNode list = root == null ? null : root.get("data");
                if (list == null || !list.isArray()) {
                    list = root == null ? null : root.get("models");
                }
                if (list == null || !list.isArray()) {
                    result.setSuccess(false);
                    result.setMessage("上游响应缺少模型列表：" + brief(text));
                    return result;
                }
                Set<String> seen = new HashSet<String>();
                for (JsonNode item : list) {
                    String name = item.isTextual() ? item.asText() : item.path("id").asText();
                    if (name == null) {
                        continue;
                    }
                    name = name.trim();
                    if (name.isEmpty() || configured.contains(name) || !seen.add(name)) {
                        continue;
                    }
                    ChannelModelCandidateVo candidate = new ChannelModelCandidateVo();
                    candidate.setModelCode(name);
                    candidate.setUpstreamModelName(name);
                    result.getModels().add(candidate);
                }
                result.setSuccess(true);
            } finally {
                closeQuietly(body);
            }
        } catch (Exception e) {
            result.setSuccess(false);
            result.setMessage("拉取模型失败：" + e.getMessage());
        }
        return result;
    }

    /** 批量保存：按渠道 + 模型编码幂等写入，已存在则更新上游名称，返回写入条数。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int batchSave(ChannelModelBatchSaveReq req) {
        required(req, "参数不能为空");
        required(req.getChannelId(), "渠道不能为空");
        ChannelPojo channel = channelDao.selectById(req.getChannelId());
        if (channel == null || Objects.equals(channel.getIsDeleted(), 1)) {
            throw PlatformException.bad("渠道不存在");
        }
        List<ChannelModelUpsertReq> models = req.getModels();
        if (models == null || models.isEmpty()) {
            throw PlatformException.bad("待保存的模型不能为空");
        }
        int count = 0;
        for (ChannelModelUpsertReq item : models) {
            if (item == null) {
                continue;
            }
            String code = item.getModelCode() == null ? null : item.getModelCode().trim();
            String upstream =
                    item.getUpstreamModelName() == null
                            ? code
                            : item.getUpstreamModelName().trim();
            if (code == null || code.isEmpty()) {
                continue;
            }
            if (code.length() > 100 || upstream.length() > 100) {
                throw PlatformException.bad("模型编码和上游模型编码最多 100 个字符");
            }
            ChannelModelPojo existing =
                    channelModelDao.selectByChannelAndCode(req.getChannelId(), code);
            if (existing != null) {
                existing.setUpstreamModelName(upstream);
                existing.setEnabled(1);
                channelModelDao.updateById(existing);
            } else {
                ChannelModelPojo mapping = new ChannelModelPojo();
                mapping.setChannelId(req.getChannelId());
                mapping.setModelCode(code);
                mapping.setUpstreamModelName(upstream);
                mapping.setEnabled(1);
                channelModelDao.insert(mapping);
            }
            count++;
        }
        return count;
    }

    /** 读取上游响应流为 UTF-8 字符串。 */
    private String read(InputStream in) throws java.io.IOException {
        if (in == null) {
            return "";
        }
        java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        int n;
        while ((n = in.read(chunk)) != -1) {
            buffer.write(chunk, 0, n);
        }
        return new String(buffer.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
    }

    /** 截断上游响应，避免错误信息过长。 */
    private String brief(String text) {
        if (text == null) {
            return "";
        }
        String value = text.trim();
        return value.length() > 500 ? value.substring(0, 500) + "..." : value;
    }

    private void closeQuietly(InputStream in) {
        if (in != null) {
            try {
                in.close();
            } catch (java.io.IOException ignored) {
            }
        }
    }
}
