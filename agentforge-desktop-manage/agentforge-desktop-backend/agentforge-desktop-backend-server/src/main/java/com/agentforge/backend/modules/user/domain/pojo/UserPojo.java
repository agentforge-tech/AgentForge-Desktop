package com.agentforge.backend.modules.user.domain.pojo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.util.Date;

@Data
@Schema(description = "UserPojo")
public class UserPojo {
    private Long id;
    private String username;
    private String passwordHash;
    private String displayName;
    private String status;
    private String remark;
    private Date createTime;
    private Date updateTime;
    private Integer isDeleted;
}
