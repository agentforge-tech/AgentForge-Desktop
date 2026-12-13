package com.agentforge.backend.modules.config.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

/**
 * 系统配置视图。敏感项（is_sensitive=1）的 configValue 在服务层掩码后返回。
 */
@Data
@Schema(description = "SystemConfigVo")
public class SystemConfigVo {
    private String configKey;
    private String configValue;
    private String valueType;
    private String displayName;
    private String description;
    private String defaultValue;
    private Integer editable;
    private Integer isSensitive;
    private Integer sort;
}
