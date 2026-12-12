package com.agentforge.backend.modules.channel.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.util.Date;

@Data
@Schema(description = "ChannelVo")
public class ChannelVo {
    private Long id;
    private Long groupId;

    private String groupName;
    private String name;
    private String provider;
    private String protocol;
    private String baseUrl;
    private Integer timeoutMs;
    private Integer maxRetries;
    private Integer priority;
    private Integer weight;
    private String status;
    private String remark;
    private Date createTime;
    private Date updateTime;
}
