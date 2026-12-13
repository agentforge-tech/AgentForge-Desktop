package com.agentforge.backend.common.config;

import java.math.BigDecimal;

/**
 * 平台运行时配置读取端口。
 *
 * <p>由 server 模块的缓存实现提供，model 模块的业务（如计费）通过该端口读取可热更新配置，
 * 避免直接依赖 Spring Environment 或数据库。读取顺序由实现保证：数据库配置 &gt; yaml 兜底 &gt; 代码默认。
 *
 * @author changlu
 */
public interface IPlatformConfig {
    String get(String key, String def);

    BigDecimal getDecimal(String key, BigDecimal def);

    int getInt(String key, int def);

    boolean getBool(String key, boolean def);
}
