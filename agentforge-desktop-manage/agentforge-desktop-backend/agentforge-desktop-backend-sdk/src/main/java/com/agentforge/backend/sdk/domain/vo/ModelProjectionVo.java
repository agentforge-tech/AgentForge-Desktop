package com.agentforge.backend.sdk.domain.vo;

import java.util.List;

public class ModelProjectionVo {
    public Long modelId;
    public String code;
    public String displayName;
    public Boolean supportsImage;
    public Boolean supportsTool;
    /** 模型参数 JSON 字符串（maxInputKTokens / maxOutputKTokens，单位 K），为空表示按注册表推断。 */
    public String modelParam;
    public Boolean free;
    public String priceLabel;
    public List<String> tags;
}
