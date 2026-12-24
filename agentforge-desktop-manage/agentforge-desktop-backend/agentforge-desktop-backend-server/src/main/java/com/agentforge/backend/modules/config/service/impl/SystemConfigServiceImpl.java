package com.agentforge.backend.modules.config.service.impl;

import static com.agentforge.backend.common.platform.BusinessSupport.copy;
import static com.agentforge.backend.common.platform.BusinessSupport.required;

import com.agentforge.backend.common.platform.PlatformException;
import com.agentforge.backend.modules.config.dao.SystemConfigDao;
import com.agentforge.backend.modules.config.domain.pojo.SystemConfigPojo;
import com.agentforge.backend.modules.config.domain.req.SystemConfigUpdateReq;
import com.agentforge.backend.modules.config.domain.vo.SystemConfigVo;
import com.agentforge.backend.modules.config.service.ISystemConfigService;
import com.agentforge.backend.modules.config.support.PlatformConfigProvider;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import javax.annotation.Resource;

/**
 * 系统配置管理：读取全部配置供后台展示，按 value_type 校验后更新并刷新缓存。
 *
 * @author changlu
 */
@Service
public class SystemConfigServiceImpl implements ISystemConfigService {

    private static final String MASK = "******";

    /**
     * 允许取 0 的数值型配置项：这些键的 0 有明确业务含义，
     * 其余 NUMBER 项仍要求正数（如积分兑换率）。
     * gateway.channel-cooldown-ms = 0 表示渠道失败不熔断（单渠道分组场景）。
     */
    private static final List<String> ZERO_ALLOWED_KEYS =
            Collections.unmodifiableList(Collections.singletonList("gateway.channel-cooldown-ms"));

    @Resource
    private SystemConfigDao systemConfigDao;

    @Resource
    private PlatformConfigProvider platformConfigProvider;

    @Override
    public List<SystemConfigVo> list() {
        List<SystemConfigVo> result = new ArrayList<SystemConfigVo>();
        for (SystemConfigPojo pojo : systemConfigDao.selectAll()) {
            SystemConfigVo vo = copy(pojo, SystemConfigVo.class);
            if (Objects.equals(pojo.getIsSensitive(), 1)) {
                vo.setConfigValue(MASK);
            }
            result.add(vo);
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(SystemConfigUpdateReq req) {
        required(req, "参数不能为空");
        required(req.getConfigKey(), "配置键不能为空");
        SystemConfigPojo pojo = systemConfigDao.selectByKey(req.getConfigKey().trim());
        if (pojo == null) {
            throw PlatformException.bad("配置项不存在");
        }
        if (Objects.equals(pojo.getEditable(), 0)) {
            throw PlatformException.bad("该项不允许修改");
        }
        String value = req.getConfigValue() == null ? null : req.getConfigValue().trim();
        required(value, "配置值不能为空");
        validate(pojo, value);
        pojo.setConfigValue(value);
        systemConfigDao.updateById(pojo);
        platformConfigProvider.refresh();
    }

    /** 按 value_type 校验配置值；NUMBER 额外要求为正数（如积分兑换率）。 */
    private void validate(SystemConfigPojo pojo, String value) {
        String type = pojo.getValueType() == null ? "STRING" : pojo.getValueType();
        switch (type) {
            case "NUMBER":
                BigDecimal number;
                try {
                    number = new BigDecimal(value);
                } catch (NumberFormatException e) {
                    throw PlatformException.bad("请输入合法数值");
                }
                if (number.signum() < 0
                        || (number.signum() == 0 && !ZERO_ALLOWED_KEYS.contains(pojo.getConfigKey()))) {
                    throw PlatformException.bad("数值必须为正数");
                }
                break;
            case "BOOLEAN":
                if (!"true".equalsIgnoreCase(value) && !"false".equalsIgnoreCase(value)) {
                    throw PlatformException.bad("请输入 true 或 false");
                }
                break;
            default:
        }
    }
}
