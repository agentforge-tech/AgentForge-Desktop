package com.agentforge.backend.sdk.domain.vo;

import java.util.List;

public class ModelProjectionVo {
    public Long modelId;
    public String code;
    public String displayName;
    public Boolean supportsImage;
    public Boolean supportsTool;
    public Boolean free;
    public String priceLabel;
    public List<String> tags;
}
