package com.agentforge.backend.modules.model.service.impl;

import static com.agentforge.backend.common.platform.BusinessSupport.copy;
import static com.agentforge.backend.common.platform.BusinessSupport.copyNonNull;
import static com.agentforge.backend.common.platform.BusinessSupport.nonNegative;
import static com.agentforge.backend.common.platform.BusinessSupport.required;
import static com.agentforge.backend.common.platform.BusinessSupport.state;

import com.agentforge.backend.common.platform.BusinessSupport;
import com.agentforge.backend.common.platform.PlatformException;
import com.agentforge.backend.domain.common.pager.PageQuery;
import com.agentforge.backend.domain.common.pager.PageResult;
import com.agentforge.backend.modules.channel.dao.ChannelDao;
import com.agentforge.backend.modules.channel.dao.ChannelModelDao;
import com.agentforge.backend.modules.channel.domain.dto.ChannelRouteDto;
import com.agentforge.backend.modules.channel.domain.pojo.ChannelModelPojo;
import com.agentforge.backend.modules.group.dao.GroupDao;
import com.agentforge.backend.modules.group.domain.pojo.GroupPojo;
import com.agentforge.backend.modules.model.dao.ModelDao;
import com.agentforge.backend.modules.model.domain.dto.ModelDetailDto;
import com.agentforge.backend.modules.model.domain.dto.ModelPageQueryDto;
import com.agentforge.backend.modules.model.domain.pojo.ModelPojo;
import com.agentforge.backend.modules.model.domain.req.ModelCopyReq;
import com.agentforge.backend.modules.model.domain.req.ModelPageQueryReq;
import com.agentforge.backend.modules.model.domain.req.ModelUpsertReq;
import com.agentforge.backend.modules.model.domain.vo.ModelCopyVo;
import com.agentforge.backend.modules.model.domain.vo.ModelProjectionListVo;
import com.agentforge.backend.modules.model.domain.vo.ModelProjectionVo;
import com.agentforge.backend.modules.model.domain.vo.ModelVo;
import com.agentforge.backend.modules.model.service.IModelService;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import javax.annotation.Resource;

/** 内置模型管理：维护计价配置、可用性、渠道映射复制和客户端模型投影。 */
@Service
public class ModelServiceImpl implements IModelService {

    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();

    @Resource
    private ModelDao modelDao;

    @Resource
    private GroupDao groupDao;

    @Resource
    private ChannelModelDao channelModelDao;

    @Resource
    private ChannelDao channelDao;

    /** 分页返回模型配置与所属分组名称。 */
    @Override
    public PageResult<List<ModelVo>> page(ModelPageQueryReq req) {
        ModelPageQueryDto filter = copy(req, ModelPageQueryDto.class);
        PageQuery<ModelPageQueryDto> query =
                BusinessSupport.page(req.getCurrentPage(), req.getPageSize(), filter);
        int count = modelDao.getPageCount(filter);
        List<ModelVo> result = new ArrayList<ModelVo>();
        if (count > 0) {
            for (ModelDetailDto model : modelDao.selectPageList(query)) {
                result.add(copy(model, ModelVo.class));
            }
        }
        return new PageResult<List<ModelVo>>(result, count, query);
    }

    /** 返回管理端模型视图。 */
    @Override
    public ModelVo get(Long id) {
        return copy(requireModel(id), ModelVo.class);
    }

    /** 管理操作内部读取实体，防止软删除记录继续被编辑或复制。 */
    private ModelPojo requireModel(Long id) {
        ModelPojo model = modelDao.selectById(id);
        if (model == null || Objects.equals(model.getIsDeleted(), 1)) {
            throw PlatformException.bad("记录不存在");
        }
        return model;
    }

    /** 保留未提交字段；存在渠道映射时，禁止直接修改编码或分组。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ModelVo save(ModelUpsertReq req) {
        required(req, "参数不能为空");
        ModelPojo previous = req.getId() == null ? null : requireModel(req.getId());
        ModelPojo model = previous == null ? new ModelPojo() : copy(previous, ModelPojo.class);
        copyNonNull(req, model);
        // 模型参数在入口统一归一：空串/空对象落 null，非法 JSON 直接报错，避免脏数据下发到客户端。
        model.setModelParam(normalizeModelParam(req.getModelParam()));
        required(model.getGroupId(), "所属分组不能为空");
        GroupPojo group = groupDao.selectById(model.getGroupId());
        if (group == null || Objects.equals(group.getIsDeleted(), 1)) {
            throw PlatformException.bad("分组不存在");
        }
        required(model.getCode(), "模型编码不能为空");
        required(model.getDisplayName(), "展示名称不能为空");
        if (!model.getCode().matches("[a-zA-Z0-9._:/-]{1,100}")) {
            throw PlatformException.bad("模型编码无效");
        }
        for (BigDecimal value :
                Arrays.asList(
                        model.getInputPrice(),
                        model.getCachedInputPrice(),
                        model.getCacheCreationPrice(),
                        model.getOutputPrice(),
                        model.getCreditMultiplier(),
                        model.getCacheRatio())) {
            nonNegative(value);
        }
        if (model.getCacheRatio() != null && model.getCacheRatio().compareTo(BigDecimal.ONE) > 0) {
            throw PlatformException.bad("缓存系数必须位于 0~1");
        }
        if (previous != null
                && (!Objects.equals(previous.getCode(), model.getCode())
                        || !Objects.equals(previous.getGroupId(), model.getGroupId()))
                && channelModelDao.countByModelCode(previous.getCode()) > 0) {
            throw PlatformException.bad("请先删除模型映射再修改编码或分组");
        }
        state(model.getStatus(), "ACTIVE", "DISABLED", "OFFLINE");
        if (previous == null) {
            modelDao.insert(model);
        } else {
            modelDao.updateById(model);
        }
        return get(model.getId());
    }

    /** 软删除模型，保留已有调用记录的历史关联。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        requireModel(id);
        modelDao.deleteById(id);
    }

    /** 网关调用前校验模型与分组状态，返回计量所需的模型配置视图。 */
    @Override
    public ModelVo findActive(String code) {
        ModelPojo model = modelDao.selectByCode(code);
        if (model == null || !"ACTIVE".equals(model.getStatus())) {
            throw new PlatformException(403, "MODEL_OFFLINE", "模型不存在或已下架");
        }
        GroupPojo group = groupDao.selectById(model.getGroupId());
        if (group == null || Objects.equals(group.getIsDeleted(), 1) || !"ACTIVE".equals(group.getStatus())) {
            throw new PlatformException(403, "MODEL_OFFLINE", "模型分组已停用");
        }
        return copy(model, ModelVo.class);
    }

    /** 查询启用的候选渠道；路由 DTO 仅供网关内部使用，包含上游凭据。 */
    @Override
    public List<ChannelRouteDto> routes(ModelVo model) {
        return channelDao.selectRoutes(model.getGroupId(), model.getCode());
    }

    /** 在同分组复制模型及其渠道映射，事务内一起提交。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ModelCopyVo copyModel(Long id, ModelCopyReq req) {
        ModelPojo source = requireModel(id);
        String code = req == null || req.getCode() == null ? "" : req.getCode().trim();
        if (code.isEmpty()) {
            code = uniqueCopyCode(source.getCode());
        } else {
            if (!code.matches("[a-zA-Z0-9._:/-]{1,100}")) {
                throw PlatformException.bad("模型编码无效");
            }
            if (modelDao.selectByCode(code) != null) {
                throw new PlatformException(409, "CONFLICT", "模型编码已存在：" + code);
            }
        }
        ModelPojo model = copy(source, ModelPojo.class);
        model.setId(null);
        model.setCode(code);
        if (req != null
                && req.getDisplayName() != null
                && !req.getDisplayName().trim().isEmpty()) {
            model.setDisplayName(req.getDisplayName().trim());
        }
        modelDao.insert(model);
        int count = 0;
        for (ChannelModelPojo sourceMapping : channelModelDao.selectByModelCode(source.getCode())) {
            ChannelModelPojo copiedMapping = new ChannelModelPojo();
            copiedMapping.setChannelId(sourceMapping.getChannelId());
            copiedMapping.setModelCode(code);
            copiedMapping.setUpstreamModelName(sourceMapping.getUpstreamModelName());
            copiedMapping.setEnabled(sourceMapping.getEnabled());
            channelModelDao.insert(copiedMapping);
            count++;
        }
        ModelCopyVo vo = new ModelCopyVo();
        vo.setModel(get(model.getId()));
        vo.setMappingCount(count);
        return vo;
    }

    /** 为复制模型生成未占用的编码，冲突时顺序追加数字。 */
    private String uniqueCopyCode(String base) {
        String candidate = base + "-copy";
        int seq = 2;
        while (modelDao.selectByCode(candidate) != null) {
            candidate = base + "-copy-" + seq;
            seq++;
        }
        return candidate;
    }

    /**
     * 归一模型参数 JSON：空串转 null；非法 JSON 直接报错，避免脏数据下发到客户端。
     *
     * <p>参数为空对象时同样落 null，表示「全部按客户端模型注册表推断」。
     */
    private static String normalizeModelParam(String modelParam) {
        if (modelParam == null || modelParam.trim().isEmpty()) {
            return null;
        }
        String trimmed = modelParam.trim();
        try {
            JsonNode node = JSON_MAPPER.readTree(trimmed);
            if (node == null || !node.isObject()) {
                throw PlatformException.bad("模型参数必须是 JSON 对象");
            }
            return node.isEmpty() ? null : trimmed;
        } catch (PlatformException e) {
            throw e;
        } catch (Exception e) {
            throw PlatformException.bad("模型参数不是合法的 JSON 对象");
        }
    }

    /** 生成客户端可见模型集合，不包含渠道地址、密钥和上游模型名。 */
    @Override
    public ModelProjectionListVo projections() {
        List<ModelProjectionVo> result = new ArrayList<ModelProjectionVo>();
        for (ModelPojo model : modelDao.selectAvailable()) {
            ModelProjectionVo vo = new ModelProjectionVo();
            vo.setModelId(model.getId());
            vo.setCode(model.getCode());
            vo.setDisplayName(model.getDisplayName());
            vo.setSupportsImage(Objects.equals(model.getSupportsImage(), 1));
            vo.setSupportsTool(Objects.equals(model.getSupportsTool(), 1));
            // 模型参数原样透传，由桌面端解析容量（为空表示按客户端模型注册表推断）。
            vo.setModelParam(model.getModelParam());
            vo.setFree(Objects.equals(model.getFree(), 1));
            vo.setPriceLabel(
                    vo.getFree()
                            ? "免费"
                            : model.getCreditMultiplier().stripTrailingZeros().toPlainString() + "x");
            vo.setTags(
                    model.getTags() == null || model.getTags().trim().isEmpty()
                            ? Collections.<String>emptyList()
                            : Arrays.asList(model.getTags().split(",")));
            result.add(vo);
        }
        ModelProjectionListVo vo = new ModelProjectionListVo();
        vo.setModels(result);
        return vo;
    }
}
