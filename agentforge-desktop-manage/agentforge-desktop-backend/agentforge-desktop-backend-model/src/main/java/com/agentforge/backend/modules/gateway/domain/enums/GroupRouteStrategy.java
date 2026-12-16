package com.agentforge.backend.modules.gateway.domain.enums;

/** 分组路由策略：与 af_group.strategy 的数值一一对应。 */
public enum GroupRouteStrategy {
    PRIORITY(1, "优先级"),
    ROUND_ROBIN(2, "轮询"),
    CACHE_STICKY(3, "缓存亲和");

    private final int code;
    private final String label;

    GroupRouteStrategy(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public int getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    /** 未知或空值统一回退到轮询，保持存量分组行为。 */
    public static GroupRouteStrategy of(Integer code) {
        if (code != null) {
            for (GroupRouteStrategy strategy : values()) {
                if (strategy.code == code) {
                    return strategy;
                }
            }
        }
        return ROUND_ROBIN;
    }

    public static boolean supports(Integer code) {
        if (code == null) {
            return true;
        }
        for (GroupRouteStrategy strategy : values()) {
            if (strategy.code == code) {
                return true;
            }
        }
        return false;
    }
}
