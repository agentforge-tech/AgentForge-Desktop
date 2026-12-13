package com.agentforge.backend.modules.config.support;

import com.agentforge.backend.common.config.IPlatformConfig;
import com.agentforge.backend.modules.config.dao.SystemConfigDao;
import com.agentforge.backend.modules.config.domain.pojo.SystemConfigPojo;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.PostConstruct;
import javax.annotation.Resource;

/**
 * 平台配置缓存门面：启动时全量加载到内存，后台修改后调用 {@link #refresh()} 即时生效。
 *
 * <p>读取优先级：数据库 config_value → 数据库 default_value → application.yaml → 代码默认值。
 * 计费属热路径，所有读取走内存，避免逐请求查库。
 *
 * @author changlu
 */
@Component
public class PlatformConfigProvider implements IPlatformConfig {

    @Resource
    private SystemConfigDao systemConfigDao;

    @Resource
    private Environment environment;

    /** 配置键 → 配置条目（含类型与兜底值）。 */
    private final Map<String, SystemConfigPojo> cache = new ConcurrentHashMap<String, SystemConfigPojo>();

    @PostConstruct
    public void load() {
        refresh();
    }

    /** 重新加载全部配置；后台保存后由 Service 调用。 */
    public synchronized void refresh() {
        Map<String, SystemConfigPojo> next = new HashMap<String, SystemConfigPojo>();
        List<SystemConfigPojo> rows = systemConfigDao.selectAll();
        if (rows != null) {
            for (SystemConfigPojo pojo : rows) {
                next.put(pojo.getConfigKey(), pojo);
            }
        }
        cache.clear();
        cache.putAll(next);
    }

    @Override
    public String get(String key, String def) {
        SystemConfigPojo pojo = cache.get(key);
        String value = pojo == null ? null : blankToNull(pojo.getConfigValue());
        if (value == null) {
            value = pojo == null ? null : blankToNull(pojo.getDefaultValue());
        }
        if (value == null) {
            value = blankToNull(environment.getProperty(key));
        }
        return value == null ? def : value;
    }

    @Override
    public BigDecimal getDecimal(String key, BigDecimal def) {
        try {
            String value = get(key, null);
            return value == null ? def : new BigDecimal(value.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    @Override
    public int getInt(String key, int def) {
        try {
            String value = get(key, null);
            return value == null ? def : Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    @Override
    public boolean getBool(String key, boolean def) {
        String value = get(key, null);
        return value == null ? def : Boolean.parseBoolean(value.trim());
    }

    private static String blankToNull(String value) {
        return value == null || value.trim().isEmpty() ? null : value;
    }
}
