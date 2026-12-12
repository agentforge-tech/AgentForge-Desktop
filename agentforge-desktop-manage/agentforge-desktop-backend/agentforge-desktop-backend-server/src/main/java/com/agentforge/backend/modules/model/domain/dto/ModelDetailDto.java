package com.agentforge.backend.modules.model.domain.dto;

import com.agentforge.backend.modules.model.domain.pojo.ModelPojo;

import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class ModelDetailDto extends ModelPojo {

    private String groupName;
}
