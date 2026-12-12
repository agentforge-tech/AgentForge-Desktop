package com.agentforge.backend.modules.channel.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
@Schema(description = "ChannelModelsVo")
public class ChannelModelsVo {
    private Boolean success;
    private Integer httpStatus;
    private String message;
    private List<String> models = new ArrayList<String>();
}
