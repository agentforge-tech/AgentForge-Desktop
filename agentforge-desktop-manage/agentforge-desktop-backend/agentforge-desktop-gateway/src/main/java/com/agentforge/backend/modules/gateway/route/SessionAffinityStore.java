package com.agentforge.backend.modules.gateway.route;

/** 会话亲和绑定端口：v1 内存实现，后续可替换为 Redis/MySQL 实现。 */
public interface SessionAffinityStore {

    /** 返回绑定渠道；未命中或已过期返回 null。 */
    Long get(String key);

    /** 首次选道后写入；已有未过期绑定时保持原渠道不变。 */
    void bindIfAbsent(String key, Long channelId, long ttlMs);

    /** 命中后续期绑定。 */
    void touch(String key, long ttlMs);

    /** 仅当当前绑定仍是该渠道时删除，避免误删并发请求刚建立的新绑定。 */
    boolean removeIfBound(String key, Long channelId);

    /** 无条件删除。 */
    void remove(String key);
}
