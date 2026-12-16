package com.agentforge.backend.modules.gateway.route;

import com.agentforge.backend.modules.gateway.domain.dto.GatewayChannelDto;

/** 一次选道结果：渠道、原因、是否命中亲和。 */
public final class RouteDecision {

    public static final String INITIAL = "INITIAL";
    public static final String STICKY_HIT = "STICKY_HIT";

    private final GatewayChannelDto channel;
    private final String reason;
    private final String affinityKey;
    private final boolean stickyHit;

    private RouteDecision(
            GatewayChannelDto channel, String reason, String affinityKey, boolean stickyHit) {
        this.channel = channel;
        this.reason = reason;
        this.affinityKey = affinityKey;
        this.stickyHit = stickyHit;
    }

    public static RouteDecision initial(GatewayChannelDto channel, String affinityKey) {
        return new RouteDecision(channel, INITIAL, affinityKey, false);
    }

    public static RouteDecision sticky(GatewayChannelDto channel, String affinityKey) {
        return new RouteDecision(channel, STICKY_HIT, affinityKey, true);
    }

    public GatewayChannelDto getChannel() {
        return channel;
    }

    public String getReason() {
        return reason;
    }

    public String getAffinityKey() {
        return affinityKey;
    }

    public boolean isStickyHit() {
        return stickyHit;
    }
}
