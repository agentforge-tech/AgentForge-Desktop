package com.agentforge.backend.modules.gateway.route;

/** 亲和键及其实际作用域，供调度与日志使用。 */
public final class AffinityKey {
    private final String key;
    private final String scope;

    public AffinityKey(String key, String scope) {
        this.key = key;
        this.scope = scope;
    }

    public String getKey() {
        return key;
    }

    public String getScope() {
        return scope;
    }
}
