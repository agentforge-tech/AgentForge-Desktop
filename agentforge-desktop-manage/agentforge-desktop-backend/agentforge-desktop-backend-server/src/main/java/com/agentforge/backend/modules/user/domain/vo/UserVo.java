package com.agentforge.backend.modules.user.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.math.BigDecimal;
import java.util.Date;

@Data
@Schema(description = "UserVo")
public class UserVo {
    private Long id;
    private String username;
    private String displayName;
    private String status;
    private String remark;
    private Date createTime;
    private Date updateTime;
    private BigDecimal creditsBalance;
    private Boolean unlimited;
}
