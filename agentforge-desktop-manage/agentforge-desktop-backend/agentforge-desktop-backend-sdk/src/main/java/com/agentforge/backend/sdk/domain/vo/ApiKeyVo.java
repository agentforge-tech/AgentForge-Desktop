package com.agentforge.backend.sdk.domain.vo;

import java.util.Date;

public class ApiKeyVo {
    public Long id;
    public Long userId;
    public String name;
    public String keyPrefix;
    public String status;
    public Date lastUsedAt;
    public Date createTime;
    public Date updateTime;
}
