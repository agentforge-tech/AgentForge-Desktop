package com.agentforge.backend.modules.channel.domain.dto;

import com.agentforge.backend.modules.channel.domain.pojo.ChannelModelPojo;

import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class ChannelModelDetailDto extends ChannelModelPojo {

    private String channelName;
}
