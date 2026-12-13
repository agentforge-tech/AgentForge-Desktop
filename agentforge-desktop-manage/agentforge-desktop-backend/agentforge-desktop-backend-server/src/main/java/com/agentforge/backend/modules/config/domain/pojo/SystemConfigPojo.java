package com.agentforge.backend.modules.config.domain.pojo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.util.Date;

@Data
@Schema(description = "SystemConfigPojo")
public class SystemConfigPojo {
    private Long id;
    private String configKey;
    private String configValue;
    private String valueType;
    private String displayName;
    private String description;
    private String defaultValue;
    private Integer editable;
    private Integer isSensitive;
    private Integer sort;
    private Date createTime;
    private Date updateTime;
    private Integer isDeleted;
}
