package com.agentforge.backend.modules.channel.domain.dto;

import com.agentforge.backend.modules.channel.domain.pojo.ChannelPojo;

import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class ChannelDetailDto extends ChannelPojo {

    private String groupName;
}
