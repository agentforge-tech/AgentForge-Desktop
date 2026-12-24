package com.agentforge.backend.modules.gateway.route;

import com.agentforge.backend.common.config.IPlatformConfig;
import com.agentforge.backend.common.platform.PlatformException;
import com.agentforge.backend.modules.gateway.domain.dto.GatewayChannelDto;
import com.agentforge.backend.modules.gateway.domain.enums.GroupRouteStrategy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 路由选择器：优先级 / 轮询 / 缓存亲和三种策略。
 *
 * <p>策略常量直接内置在实现类里，v1 不接配置中心，保持核心简单。
 */
@Component
public class ChannelSelector {
    private static final Logger LOGGER = LoggerFactory.getLogger(ChannelSelector.class);
    private static final String GW_LOG_PREFIX = "[gateway][requestId={}] ";

    private static final String AFFINITY_SCOPE = "auto";
    private static final long AFFINITY_TTL_MS = 30 * 60 * 1000L;
    private static final int MAX_ATTEMPTS = 3;
    /** 默认熔断冷却 30 秒，可被 gateway.channel-cooldown-ms 覆盖；0 表示失败不熔断。 */
    private static final long DEFAULT_CHANNEL_COOLDOWN_MS = 30_000L;

    private final ConcurrentHashMap<String, AtomicLong> cursors =
            new ConcurrentHashMap<String, AtomicLong>();
    private final SessionAffinityStore affinity;
    private final ChannelHealthRegistry health;

    /** 运行时配置读取端口；单测未注入时回退默认冷却时长。 */
    @Autowired(required = false)
    private IPlatformConfig platformConfig;

    public ChannelSelector(SessionAffinityStore affinity, ChannelHealthRegistry health) {
        this.affinity = affinity;
        this.health = health;
    }

    public static int maxAttempts() {
        return MAX_ATTEMPTS;
    }

    /** 当前熔断冷却时长（毫秒）；0 = 关闭熔断，负值按默认值处理。 */
    long channelCooldownMs() {
        if (platformConfig == null) {
            return DEFAULT_CHANNEL_COOLDOWN_MS;
        }
        try {
            String raw = platformConfig.get("gateway.channel-cooldown-ms", null);
            if (raw == null || raw.trim().isEmpty()) {
                return DEFAULT_CHANNEL_COOLDOWN_MS;
            }
            long parsed = Long.parseLong(raw.trim());
            return parsed < 0 ? DEFAULT_CHANNEL_COOLDOWN_MS : parsed;
        } catch (Exception e) {
            return DEFAULT_CHANNEL_COOLDOWN_MS;
        }
    }

    public RouteDecision select(
            RouteContext ctx, List<GatewayChannelDto> routes, Set<Long> excluded) {
        List<GatewayChannelDto> usable = new ArrayList<GatewayChannelDto>();
        for (GatewayChannelDto route : routes) {
            if (route.getId() != null
                    && !excluded.contains(route.getId())
                    && health.isAvailable(route.getId())) {
                usable.add(route);
            }
        }
        if (usable.isEmpty()) {
            LOGGER.warn(
                    GW_LOG_PREFIX + "route.no_available userId={} groupId={} modelCode={} routes={} excluded={}",
                    ctx.getRequestId(),
                    ctx.getUserId(),
                    ctx.getGroupId(),
                    ctx.getModelCode(),
                    routes == null ? 0 : routes.size(),
                    excluded == null ? 0 : excluded.size());
            throw new PlatformException(503, "NO_AVAILABLE_CHANNEL", "暂无可用渠道");
        }
        usable.sort(
                (a, b) -> {
                    int byPriority = Integer.compare(priorityOf(a), priorityOf(b));
                    return byPriority != 0 ? byPriority : Long.compare(a.getId(), b.getId());
                });
        long minPriority = priorityOf(usable.get(0));

        AffinityKey affinityKey = null;
        if (ctx.getStrategy() == GroupRouteStrategy.CACHE_STICKY) {
            affinityKey = AffinityKeyResolver.resolve(ctx, AFFINITY_SCOPE);
            Long bound = affinity.get(affinityKey.getKey());
            if (bound != null) {
                GatewayChannelDto sticky = find(usable, bound);
                if (sticky != null && priorityOf(sticky) == minPriority) {
                    affinity.touch(affinityKey.getKey(), AFFINITY_TTL_MS);
                    logSelect(ctx, affinityKey, RouteDecision.STICKY_HIT, sticky);
                    return RouteDecision.sticky(sticky, affinityKey.getKey());
                }
                affinity.remove(affinityKey.getKey());
            }
        }

        GatewayChannelDto chosen =
                chooseInitial(ctx.getStrategy(), usable, minPriority, ctx);
        if (affinityKey != null) {
            affinity.bindIfAbsent(affinityKey.getKey(), chosen.getId(), AFFINITY_TTL_MS);
        }
        logSelect(ctx, affinityKey, RouteDecision.INITIAL, chosen);
        return RouteDecision.initial(chosen, affinityKey == null ? null : affinityKey.getKey());
    }

    public void onSuccess(RouteContext ctx, RouteDecision decision) {
        health.onSuccess(decision.getChannel().getId());
        LOGGER.info(
                GW_LOG_PREFIX + "route.success userId={} groupId={} modelCode={} channelId={} reason={}",
                ctx.getRequestId(),
                ctx.getUserId(),
                ctx.getGroupId(),
                ctx.getModelCode(),
                decision.getChannel().getId(),
                decision.getReason());
    }

    /**
     * 记录一次渠道失败。
     *
     * @param configurationError 是否为渠道配置错误（密钥错/权限不足/模型名错）
     */
    public void onFailure(
            RouteContext ctx, RouteDecision decision, String reason, boolean configurationError) {
        // 配置类错误不熔断：否则下一次请求会变成「暂无可用渠道」，
        // 把可定位的配置问题掩盖成容量问题。
        // 请求级错误（上下文超限/流内 INVALID_RESPONSE）同样不熔断：渠道本身是健康的，
        // 失败源于本次请求内容，熔断反而会把问题放大成整组不可用。
        long cooldownMs = channelCooldownMs();
        if (!configurationError && cooldownMs > 0) {
            health.onFailure(decision.getChannel().getId(), cooldownMs);
        }
        // 亲和绑定仍需解除：配置错了也应切断粘性，避免同一会话持续命中错误渠道。
        if (decision.getAffinityKey() != null) {
            affinity.removeIfBound(decision.getAffinityKey(), decision.getChannel().getId());
        }
        boolean circuit = !configurationError && cooldownMs > 0;
        LOGGER.warn(
                GW_LOG_PREFIX
                        + "route.failover userId={} groupId={} modelCode={} channelId={} reason={} circuit={} cooldownMs={}",
                ctx.getRequestId(),
                ctx.getUserId(),
                ctx.getGroupId(),
                ctx.getModelCode(),
                decision.getChannel().getId(),
                reason,
                circuit,
                circuit ? cooldownMs : 0);
    }

    private void logSelect(
            RouteContext ctx, AffinityKey affinityKey, String reason, GatewayChannelDto channel) {
        LOGGER.info(
                GW_LOG_PREFIX + "route.select userId={} groupId={} modelCode={} strategy={} scope={} reason={} channelId={} affinityKey={}",
                ctx.getRequestId(),
                ctx.getUserId(),
                ctx.getGroupId(),
                ctx.getModelCode(),
                ctx.getStrategy().getCode(),
                affinityKey == null ? "-" : affinityKey.getScope(),
                reason,
                channel.getId(),
                affinityKey == null ? "-" : affinityKey.getKey());
    }

    private GatewayChannelDto chooseInitial(
            GroupRouteStrategy strategy, List<GatewayChannelDto> usable, long minPriority, RouteContext ctx) {
        List<GatewayChannelDto> tier = new ArrayList<GatewayChannelDto>();
        for (GatewayChannelDto route : usable) {
            if (priorityOf(route) == minPriority) {
                tier.add(route);
            }
        }
        if (tier.isEmpty()) {
            tier = usable;
        }
        if (strategy == GroupRouteStrategy.PRIORITY) {
            return tier.get(0);
        }
        if (strategy == GroupRouteStrategy.ROUND_ROBIN) {
            String cursorKey = "rr:" + ctx.getGroupId() + ":" + ctx.getModelCode();
            long cursor = cursors.computeIfAbsent(cursorKey, k -> new AtomicLong()).getAndIncrement();
            return tier.get((int) Math.floorMod(cursor, (long) tier.size()));
        }
        return weightedRandom(tier);
    }

    private GatewayChannelDto weightedRandom(List<GatewayChannelDto> tier) {
        int total = 0;
        for (GatewayChannelDto route : tier) {
            total += weightOf(route);
        }
        if (total <= 0) {
            return tier.get(0);
        }
        int hit = ThreadLocalRandom.current().nextInt(total);
        for (GatewayChannelDto route : tier) {
            hit -= weightOf(route);
            if (hit < 0) {
                return route;
            }
        }
        return tier.get(tier.size() - 1);
    }

    private static GatewayChannelDto find(List<GatewayChannelDto> routes, Long channelId) {
        for (GatewayChannelDto route : routes) {
            if (channelId.equals(route.getId())) {
                return route;
            }
        }
        return null;
    }

    private static int priorityOf(GatewayChannelDto route) {
        return route.getPriority() == null ? 0 : route.getPriority();
    }

    private static int weightOf(GatewayChannelDto route) {
        Integer weight = route.getWeight();
        return weight == null || weight <= 0 ? 1 : weight;
    }
}
