package com.agentforge.backend.modules.gateway.route;

import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;

/** 渠道运行期健康状态：失败后固定冷却，成功即恢复。 */
@Component
public class ChannelHealthRegistry {

    private final ConcurrentHashMap<Long, State> states =
            new ConcurrentHashMap<Long, State>();

    private static final class State {
        private volatile long cooldownUntil;
        private volatile int failures;
    }

    public boolean isAvailable(Long channelId) {
        if (channelId == null) {
            return false;
        }
        State state = states.get(channelId);
        if (state == null) {
            return true;
        }
        if (state.cooldownUntil <= System.currentTimeMillis()) {
            states.remove(channelId, state);
            return true;
        }
        return false;
    }

    public void onSuccess(Long channelId) {
        if (channelId != null) {
            states.remove(channelId);
        }
    }

    public void onFailure(Long channelId, long cooldownMs) {
        if (channelId == null) {
            return;
        }
        State state = states.computeIfAbsent(channelId, k -> new State());
        state.failures = state.failures + 1;
        state.cooldownUntil = System.currentTimeMillis() + Math.max(1, cooldownMs);
    }
}
