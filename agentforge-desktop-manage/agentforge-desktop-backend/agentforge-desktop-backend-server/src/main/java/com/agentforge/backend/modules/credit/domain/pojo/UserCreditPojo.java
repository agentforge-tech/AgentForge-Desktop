package com.agentforge.backend.modules.credit.domain.pojo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.math.BigDecimal;
import java.util.Date;

@Data
@Schema(description = "UserCreditPojo")
public class UserCreditPojo {
    private Long id;
    private Long userId;
    private BigDecimal creditsBalance;
    private Integer unlimited;
    private Date createTime;
    private Date updateTime;
    private Integer isDeleted;
}
