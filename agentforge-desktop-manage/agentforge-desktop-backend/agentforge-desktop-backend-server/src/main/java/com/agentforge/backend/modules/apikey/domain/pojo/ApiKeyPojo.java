package com.agentforge.backend.modules.apikey.domain.pojo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.util.Date;

@Data
@Schema(description = "ApiKeyPojo")
public class ApiKeyPojo {
    private Long id;
    private Long userId;
    private String name;
    private String keyPrefix;
    private String keyHash;
    private String status;
    private Date lastUsedAt;
    private Date createTime;
    private Date updateTime;
}
