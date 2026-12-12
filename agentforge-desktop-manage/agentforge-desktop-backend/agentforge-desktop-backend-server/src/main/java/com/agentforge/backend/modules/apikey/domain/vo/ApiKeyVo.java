package com.agentforge.backend.modules.apikey.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.util.Date;

@Data
@Schema(description = "ApiKeyVo")
public class ApiKeyVo {
    private Long id;
    private Long userId;
    private String name;
    private String keyPrefix;
    private String status;
    private Date lastUsedAt;
    private Date createTime;
    private Date updateTime;
}
