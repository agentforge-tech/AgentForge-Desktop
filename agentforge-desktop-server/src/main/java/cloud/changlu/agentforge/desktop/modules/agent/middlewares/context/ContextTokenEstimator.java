package cloud.changlu.agentforge.desktop.modules.agent.middlewares.context;

import cloud.changlu.agentforge.agent.extend.middlewares.compact.TokenStatsUtil;
import cloud.changlu.agentforge.model.chat.message.ChatMessage;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 上下文 Token 估算器：首轮全量统计，之后只对新增尾部消息做增量累加。
 *
 * <p>数据源是本轮发给模型的 memory 快照（{@code ChatRequest.messages()}）。Agent memory 以尾部追加为主、
 * 窗口裁剪只发生在头部，因此只要「上次最后一条消息」仍在原位置，就说明前缀没变，可以只算新增尾部； 一旦长度变短或尾部锚点不一致，回退全量重算，保证结果准确。
 *
 * <p>按 memoryId 分片缓存；Cache 为不可变对象，整体替换，避免并发写坏。
 */
public final class ContextTokenEstimator {

    private final Map<Object, Cache> caches = new ConcurrentHashMap<Object, Cache>();

    public int estimate(Object memoryId, List<ChatMessage> messages) {
        if (messages == null || messages.isEmpty()) {
            caches.remove(memoryId);
            return 0;
        }
        int size = messages.size();
        Cache cache = caches.get(memoryId);

        // 首次 / 窗口裁剪（变短）/ 前缀被改写（尾部锚点不一致） -> 全量重算。
        if (cache == null
                || size < cache.lastCount
                || !signature(messages.get(cache.lastCount - 1)).equals(cache.lastTailSignature)) {
            int total = TokenStatsUtil.estimateTotalTokens(messages);
            caches.put(memoryId, new Cache(size, total, signature(messages.get(size - 1))));
            return total;
        }

        // 追加场景：只估算新增尾部。
        int total = cache.estimatedTokens;
        for (int i = cache.lastCount; i < size; i++) {
            total += TokenStatsUtil.estimateMessageTokens(messages.get(i));
        }
        caches.put(memoryId, new Cache(size, total, signature(messages.get(size - 1))));
        return total;
    }

    public void evict(Object memoryId) {
        caches.remove(memoryId);
    }

    /** 轻量锚点：类型 + 文本长度 + 文本 hash，只对单条消息计算。 */
    private static String signature(ChatMessage message) {
        String text = TokenStatsUtil.getMessageContent(message);
        return message.type()
                + ":"
                + (text == null ? 0 : text.length())
                + ":"
                + (text == null ? 0 : text.hashCode());
    }

    private static final class Cache {
        private final int lastCount;
        private final int estimatedTokens;
        private final String lastTailSignature;

        private Cache(int lastCount, int estimatedTokens, String lastTailSignature) {
            this.lastCount = lastCount;
            this.estimatedTokens = estimatedTokens;
            this.lastTailSignature = lastTailSignature;
        }
    }
}
