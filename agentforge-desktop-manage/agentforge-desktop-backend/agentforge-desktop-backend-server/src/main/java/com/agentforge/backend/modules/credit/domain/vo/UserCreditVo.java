package com.agentforge.backend.modules.credit.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.math.BigDecimal;
import java.util.Date;

@Data
@Schema(description = "UserCreditVo")
public class UserCreditVo {
    private Long id;
    private Long userId;
    private BigDecimal creditsBalance;
    private Integer unlimited;
    private Date createTime;
    private Date updateTime;
}
