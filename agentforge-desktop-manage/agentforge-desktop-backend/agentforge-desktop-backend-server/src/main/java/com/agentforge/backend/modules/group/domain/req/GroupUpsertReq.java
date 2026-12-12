package com.agentforge.backend.modules.group.domain.req;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

@Data
@Schema(description = "GroupUpsertReq")
public class GroupUpsertReq {
    private Long id;
    private String name;
    private Integer strategy;
    private String status;
    private String remark;
}
