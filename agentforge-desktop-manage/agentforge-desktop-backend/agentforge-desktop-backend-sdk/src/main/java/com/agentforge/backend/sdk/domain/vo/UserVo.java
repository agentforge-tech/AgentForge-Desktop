package com.agentforge.backend.sdk.domain.vo;

import java.math.BigDecimal;
import java.util.Date;

public class UserVo {
    public Long id;
    public String username;
    public String displayName;
    public String status;
    public String remark;
    public Date createTime;
    public Date updateTime;
    public BigDecimal creditsBalance;
    public Boolean unlimited;
}
