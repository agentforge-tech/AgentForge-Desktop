package com.agentforge.backend.modules.channel.domain.pojo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.util.Date;

@Data
@Schema(description = "ChannelPojo")
public class ChannelPojo {
    private Long id;
    private Long groupId;
    private String name;
    private String provider;
    private String protocol;
    private String baseUrl;
    private String apiKeyCipher;
    private Integer timeoutMs;
    private Integer maxRetries;
    private Integer priority;
    private Integer weight;
    private String status;
    private String remark;
    private Date createTime;
    private Date updateTime;
    private Integer isDeleted;
}
