package com.agentforge.backend.modules.channel.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
@Schema(description = "ChannelModelCandidatesVo")
public class ChannelModelCandidatesVo {
    private Boolean success;
    private Integer httpStatus;
    private String message;
    private List<ChannelModelCandidateVo> models = new ArrayList<ChannelModelCandidateVo>();
}
