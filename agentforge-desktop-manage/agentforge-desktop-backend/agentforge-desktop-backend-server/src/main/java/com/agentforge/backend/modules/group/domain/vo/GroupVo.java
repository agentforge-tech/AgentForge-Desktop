package com.agentforge.backend.modules.group.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.util.Date;

@Data
@Schema(description = "GroupVo")
public class GroupVo {
    private Long id;
    private String name;

    private Integer modelCount;

    private Integer channelCount;
    private Integer strategy;
    private String status;
    private String remark;
    private Date createTime;
    private Date updateTime;
}
