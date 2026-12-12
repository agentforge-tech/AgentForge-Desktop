package com.agentforge.backend.modules.group.domain.pojo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.util.Date;

@Data
@Schema(description = "GroupPojo")
public class GroupPojo {
    private Long id;
    private String name;
    private Integer strategy;
    private String status;
    private String remark;
    private Date createTime;
    private Date updateTime;
    private Integer isDeleted;
}
