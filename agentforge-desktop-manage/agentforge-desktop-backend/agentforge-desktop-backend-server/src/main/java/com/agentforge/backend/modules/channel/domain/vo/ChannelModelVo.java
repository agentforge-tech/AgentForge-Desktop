package com.agentforge.backend.modules.channel.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.util.Date;

@Data
@Schema(description = "ChannelModelVo")
public class ChannelModelVo {
    private Long id;
    private Long channelId;

    private String channelName;
    private String modelCode;
    private String upstreamModelName;
    private Integer enabled;
    private Date createTime;
    private Date updateTime;
}
