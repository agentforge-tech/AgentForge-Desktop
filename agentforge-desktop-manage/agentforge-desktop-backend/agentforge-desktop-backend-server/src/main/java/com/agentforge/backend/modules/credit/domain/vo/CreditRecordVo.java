package com.agentforge.backend.modules.credit.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

import java.math.BigDecimal;
import java.util.Date;

@Data
@Schema(description = "CreditRecordVo")
public class CreditRecordVo {
    private Long id;
    private Long userId;
    private BigDecimal changeCredits;
    private String type;
    private String source;
    private String requestId;
    private String remark;
    private Date createTime;
}
