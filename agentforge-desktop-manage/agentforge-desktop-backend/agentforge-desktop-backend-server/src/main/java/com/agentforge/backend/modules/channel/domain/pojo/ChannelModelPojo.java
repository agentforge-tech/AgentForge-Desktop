package com.agentforge.backend.modules.channel.domain.pojo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.util.Date;

@Data
@Schema(description = "ChannelModelPojo")
public class ChannelModelPojo {
    private Long id;
    private Long channelId;
    private String modelCode;
    private String upstreamModelName;
    private Integer enabled;
    private Date createTime;
    private Date updateTime;
}
