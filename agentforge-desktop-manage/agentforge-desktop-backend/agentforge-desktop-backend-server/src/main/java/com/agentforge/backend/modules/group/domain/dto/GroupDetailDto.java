package com.agentforge.backend.modules.group.domain.dto;

import com.agentforge.backend.modules.group.domain.pojo.GroupPojo;

import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class GroupDetailDto extends GroupPojo {

    private Integer modelCount;

    private Integer channelCount;
}
