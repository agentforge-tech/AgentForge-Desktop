# AgentForge Desktop 上下文用量事件落地方案（Context Usage）

> 适用版本：Desktop 1.0.x / agentforge-agent-core 1.0.4
> 适用模块：`agentforge-desktop-server`、`agentforge-desktop-ui`
> 目标：每轮 LLM 调用完成后，向后端 SSE / 事件流推送一条「上下文用量」事件；
> 页面右上角计划看板的「上下文」区块随事件实时更新（`tokens` + `cache used`）。
> 本文是**唯一落地方案文档**：包含数据口径、事件协议、后端中间件、增量统计性能设计、前端对接、验证与改动清单。

---

## 一、背景与目标

### 1.1、要解决的问题

当前右上角计划看板里的「上下文」数值是前端写死的（`PlanSidePanel.vue` 中的 `contextTokens` / `contextUsed`）。需要改成：

1. 每轮 LLM 调用完成后，后端计算一次上下文用量；
2. 通过现有流式事件通道推送给页面；
3. 页面「上下文」区块实时更新，并在历史会话重放时能还原最近一次的数值。

### 1.2、展示口径

| 指标 | 含义 | 计算口径 |
|---|---|---|
| `tokens` | 当前上下文大小（展示为 `152,336 tokens`） | **从 Agent memory 统计**：`TokenStatsUtil.estimateTotalTokens(chatContext.getChatMemory().messages())`，在 `beforeModelCall` 时抓取本轮实际发送给模型的消息列表 |
| `cacheUsed` | 缓存命中比例（展示为 `0% cache used`） | **整个会话累计**：`ΣcachedTokens / ΣinputTokens`，在每轮 `afterModelCall` 累加本会话所有模型调用的 TokenUsage 后计算 |

补充字段（可选，便于排查/扩展）：

| 字段 | 含义 |
|---|---|
| `roundInputTokens` / `roundCachedTokens` | 本轮模型调用的输入 / 命中缓存 token |
| `inputTokens` / `cachedTokens` | 本会话累计的输入 / 命中缓存 token（用于计算 `cacheUsedPercent`） |
| `outputTokens` / `totalTokens` | 本轮输出 / 总 token |
| `step` | 当前 ReAct Loop |
| `questionRound` | 当前用户提问轮次 |

> 口径说明：
> 1. **上下文大小来自 Agent memory，而不是模型返回的 `inputTokens`。** Agent 每轮把 `ChatMemory.messages()` 发给模型，因此上下文大小应以 memory 中消息的估算 token 为准；框架已提供 `cloud.changlu.agentforge.agent.extend.middlewares.compact.TokenStatsUtil`，直接复用，无需引入额外分词器。
> 2. **缓存命中率是整个会话监控统计，而不是单轮。** 同一 `memoryId` 下累计所有模型调用的 `inputTokens` 与 `cachedTokens`，再计算 `ΣcachedTokens / ΣinputTokens`，反映会话维度的缓存效果。
> 3. memory 里的消息会随轮次增长，因此 `tokens` 呈递增趋势，这是预期行为。

### 1.3、非目标

1. 不把该数据写入 ChatMemory，也不影响下一轮模型上下文。
2. 不替换已有的 Session / message / events / trace 持久化语义。
3. 首版不计算「上下文窗口上限 / 剩余可用」；如模型供应商未提供窗口大小，只展示已用量。
4. 不逐 token 推送，只在每轮模型响应完成后推送一次。

### 1.4、实施步骤总览

按以下顺序落地，每一步都可独立验证：

1. **后端事件协议**：`AgentStreamEventEnums` 增加 `CONTEXT` / `USAGE`，新增 `AgentContextUsageProcessor`。
2. **后端统计与推送**：新增 `ContextUsageMiddleware`（`beforeModelCall` 统计 memory 上下文，`afterModelCall` 累加会话缓存并推送）。
3. **增量性能**：新增 `ContextTokenEstimator`（首轮全量、后续只算新增尾部，见 5.2）。
4. **装配**：`AgentRuntimeService.build()` 注册中间件。
5. **前端解析**：新增 `contextUsageEvent.js`，`ChatWorkbench` 处理 `context/usage` 事件与 `latestContextUsage` 计算属性。
6. **前端展示**：`PlanSidePanel` 改为 props 驱动；`sessionReplay` 支持历史还原。
7. **验证**：后端事件与口径、前端实时刷新与历史还原（见第八节）。

---

## 二、现有链路复用点

| 能力 | 现有实现 | 复用方式 |
|---|---|---|
| 流式事件模型 | `StreamEventResponse`（`event` / `type` / `content` / `isFinish`） | 新增 `event=context`、`type=usage` |
| 事件推送 | `ServiceStreamingMiddleware.publish(memoryId, event)` | 中间件直接复用 |
| 事件持久化/重放 | `SessionLifecycleMiddleware.collectEvent(memoryId, event)` | 上下文事件也落 events，历史可还原 |
| 桌面事件枚举 | `AgentStreamEventEnums.EventEnum/TypeEnum` | 新增 `CONTEXT` / `USAGE` |
| 事件处理器 | `AgentSessionProcessor` / `AgentPreviewProcessor` | 新增 `AgentContextUsageProcessor` |
| 模型完成回调 | `IStreamingIAgentMiddleware.afterModelCall(step, req, resp, ctx)` | 新中间件实现该回调 |
| 前端事件分发 | `ChatWorkbench.handleEvent()` / `sessionReplay.js` | 增加 `context` 分支 |
| 右上角面板 | `PlanSidePanel.vue` | 展示改为 props 驱动 |

关键事实：

1. 桌面端走 `runStream`，`afterModelCall` 在每轮模型完整响应到达后触发（流式路径也会触发）。
2. `afterModelCall` 的 `ChatResponse` 已带 `tokenUsage()`，字段包含 `inputTokens` / `outputTokens` / `totalTokens` / `cachedTokens`；这是**单轮**用量，用于累加会话级缓存统计。
3. `AgentChatContext.getChatMemory().messages()` 即本轮发送给模型的上下文；框架已提供 `TokenStatsUtil.estimateTotalTokens(messages)` 可直接估算上下文大小。
4. `ServiceStreamingMiddleware.publish` 与 `SessionLifecycleMiddleware.collectEvent` 都是 public，可被独立中间件调用。
5. `events` 已经用于历史重放，上下文事件写入后，`sessionReplay.js` 可自然还原。

---

## 三、总体方案

```text
AgentRuntimeService.build()
   └── 注册 ContextUsageMiddleware（afterModelCall）
                │
                ▼
    每轮 LLM 完成 afterModelCall
                ├── 计算 tokens / cacheUsed
                ├── AgentContextUsageProcessor.usage(...)  -> StreamEventResponse
                ├── ServiceStreamingMiddleware.publish(memoryId, event)   -> SSE
                └── SessionLifecycleMiddleware.collectEvent(memoryId, event) -> events 持久化
                │
                ▼
   前端 ChatWorkbench.handleEvent()
                └── event=context/type=usage
                      ├── 实时更新当前回答消息的 contextUsage
                      └── latestContextUsage 计算属性 -> PlanSidePanel 上下文区块刷新
```

设计原则：

1. **独立中间件**：上下文用量与普通消息流解耦，单独实现 `ContextUsageMiddleware`，不改 `ServiceStreamingMiddleware` 主逻辑（`afterModelCall` 目前仅有一行调试输出）。
2. **每轮一次**：`afterModelCall` 天然按 ReAct Loop 触发，一次模型响应只推一条。
3. **可观测旁路**：任何计算/推送异常只记日志，不影响 Agent 主流程。
4. **事件可重放**：同时 `publish` + `collectEvent`，历史会话能恢复最近一次上下文数值。

---

## 四、事件协议

### 4.1、事件结构

```json
{
  "event": "context",
  "type": "usage",
  "isFinish": false,
  "content": {
    "tokens": 152336,
    "cacheUsedPercent": 0,
    "cachedTokens": 0,
    "inputTokens": 152340,
    "roundCachedTokens": 0,
    "roundInputTokens": 5120,
    "outputTokens": 412,
    "totalTokens": 5532,
    "step": 2,
    "questionRound": 1
  }
}
```

字段说明：

| 字段 | 类型 | 说明 |
|---|---|---|
| `tokens` | number | 当前上下文大小（Agent memory 估算 token，见 1.2） |
| `cacheUsedPercent` | number | **会话累计**缓存命中百分比，`ΣcachedTokens / ΣinputTokens`，0~100 |
| `cachedTokens` / `inputTokens` | number | 本会话累计命中缓存 / 输入 token（用于计算上面的百分比） |
| `roundCachedTokens` / `roundInputTokens` | number | 本轮模型调用的原始 TokenUsage（排查用） |
| `outputTokens` / `totalTokens` | number | 本轮输出 / 总 token |
| `step` | number | 当前 ReAct Loop |
| `questionRound` | number | 当前提问轮次（读取 extensions） |

> `content` 直接放对象即可（`StreamEventResponse.content` 为 `Object`），SSE 序列化由现有通道完成。

### 4.2、新增枚举

在 `AgentStreamEventEnums` 中补充：

```java
public enum EventEnum {
    SESSION("session", "会话事件", TypeEnum.TITLE),
    PREVIEW("preview", "资源产物事件", TypeEnum.RESOURCE),
    CONTEXT("context", "上下文用量事件", TypeEnum.USAGE);
    // ...
}

public enum TypeEnum {
    TITLE("title", "会话标题更新"),
    RESOURCE("resource", "会话资源产物列表"),
    USAGE("usage", "上下文 token 用量");
    // ...
}
```

### 4.3、新增事件处理器

`modules/agent/protocal/processor/AgentContextUsageProcessor.java`（处理器与其它 processor 同包）：

```java
public final class AgentContextUsageProcessor {

    private AgentContextUsageProcessor() {}

    public static StreamEventResponse usage(Map<String, Object> content) {
        StreamEventResponse event = new StreamEventResponse();
        event.setEvent(AgentStreamEventEnums.EventEnum.CONTEXT.getCode());
        event.setType(AgentStreamEventEnums.TypeEnum.USAGE.getCode());
        event.setContent(content);
        event.setIsFinish(false);
        return event;
    }
}
```

---

## 五、后端中间件实现

### 5.1、新增 ContextUsageMiddleware

`modules/agent/middlewares/context/ContextUsageMiddleware.java`：

- `beforeModelCall`：抓取本轮「Agent memory → 请求消息」的估算 token，暂存到 `AgentChatContext` 扩展；
- `afterModelCall`：累加**会话级**缓存统计，推送 `context/usage` 事件；
- 数据源为 Agent memory（`ChatMemory.messages()`）；实现上直接使用本轮的 `ChatRequest.messages()`，它是 memory 在本轮请求中的投影快照，内容一致，可避免再次读库解码。

```java
public class ContextUsageMiddleware implements IStreamingIAgentMiddleware {

    private static final Logger log = LoggerFactory.getLogger(ContextUsageMiddleware.class);
    private static final String EXT_CONTEXT_TOKENS = "agentforge.context.tokens";

    private final ServiceStreamingMiddleware streamingMiddleware;
    private final SessionLifecycleMiddleware lifecycleMiddleware;
    private final ContextTokenEstimator tokenEstimator;
    /** memoryId -> 会话级缓存统计（跨多轮、跨多次提问累计） */
    private final Map<Object, SessionCacheStats> cacheStats =
            new ConcurrentHashMap<Object, SessionCacheStats>();

    public ContextUsageMiddleware(
            ServiceStreamingMiddleware streamingMiddleware,
            SessionLifecycleMiddleware lifecycleMiddleware,
            ContextTokenEstimator tokenEstimator) {
        this.streamingMiddleware = streamingMiddleware;
        this.lifecycleMiddleware = lifecycleMiddleware;
        this.tokenEstimator = tokenEstimator;
    }

    @Override
    public ChatRequest beforeModelCall(
            int currentStep, ChatRequest request, AgentChatContext context) {
        try {
            if (context != null && request != null) {
                // 本轮发给模型的 memory 快照，按增量方式估算上下文 token
                int tokens = tokenEstimator.estimate(context.getMemoryId(), request.messages());
                context.putExtension(EXT_CONTEXT_TOKENS, tokens);
            }
        } catch (RuntimeException e) {
            log.warn("estimate context tokens failed, step={}", currentStep, e);
        }
        return request;
    }

    @Override
    public ChatResponse afterModelCall(
            int currentStep,
            ChatRequest request,
            ChatResponse response,
            AgentChatContext context) {
        try {
            if (context == null || response == null) {
                return response;
            }
            TokenUsage usage = response.tokenUsage();
            if (usage == null) {
                return response;
            }
            Object memoryId = context.getMemoryId();

            // 会话级累计缓存命中率：Σcached / Σinput
            SessionCacheStats stats =
                    cacheStats.computeIfAbsent(memoryId, key -> new SessionCacheStats());
            long totalInput;
            long totalCached;
            synchronized (stats) {
                stats.inputTokens += usage.inputTokens();
                stats.cachedTokens += usage.cachedTokens();
                totalInput = stats.inputTokens;
                totalCached = stats.cachedTokens;
            }
            int percent = totalInput > 0 ? (int) Math.round(totalCached * 100.0 / totalInput) : 0;

            Object pending = context.getExtension(EXT_CONTEXT_TOKENS);
            long tokens = pending instanceof Number ? ((Number) pending).longValue() : 0L;
            context.getExtensions().remove(EXT_CONTEXT_TOKENS);

            Map<String, Object> content = new LinkedHashMap<String, Object>();
            content.put("tokens", tokens);
            content.put("cacheUsedPercent", percent);
            content.put("cachedTokens", totalCached);
            content.put("inputTokens", totalInput);
            content.put("roundCachedTokens", usage.cachedTokens());
            content.put("roundInputTokens", usage.inputTokens());
            content.put("outputTokens", usage.outputTokens());
            content.put("totalTokens", usage.totalTokens());
            content.put("step", currentStep);
            content.put("questionRound", resolveRound(context));

            StreamEventResponse event = AgentContextUsageProcessor.usage(content);
            streamingMiddleware.publish(memoryId, event);
            lifecycleMiddleware.collectEvent(memoryId, event);
        } catch (RuntimeException e) {
            log.warn("push context usage failed, step={}", currentStep, e);
        }
        return response;
    }

    /** 会话删除时清理累计状态，避免内存常驻。 */
    public void evictSession(Object memoryId) {
        cacheStats.remove(memoryId);
        tokenEstimator.evict(memoryId);
    }

    private int resolveRound(AgentChatContext context) {
        Object value = context.getExtension(DesktopTraceMiddleware.EXT_QUESTION_ROUND);
        return value instanceof Number ? ((Number) value).intValue() : 0;
    }

    private static final class SessionCacheStats {
        private long inputTokens;
        private long cachedTokens;
    }
}
```

> `questionRound` 复用上一阶段 trace 的 extension key（`DesktopTraceMiddleware.EXT_QUESTION_ROUND`），无需新增透传。

### 5.2、性能：上下文 token 首轮全量、后续增量统计

每轮全量遍历 memory 做文本估算的复杂度是 O(历史总长度)；桌面端直接调用 `ChatMemory.messages()` 还会再次从 SQLite 解码整段 memory JSON。优化思路：

1. **数据源复用本轮请求消息**：`ChatRequest.messages()` 是 Agent 用当前 memory 构建的请求快照，内容等价于 `ChatMemory.messages()`，直接使用可避免二次读库解码。
2. **首轮全量、后续增量**：为每个 `memoryId` 缓存上次统计结果，后续只估算新增尾部消息。
3. **非追加变化回退全量**：窗口裁剪、前缀改写、清空时回退全量重算，保证准确。

#### 5.2.1、缓存结构

```text
Cache
├── lastCount          上一次统计时的消息条数
├── estimatedTokens    上一次统计得到的上下文 token 总数
└── lastTailSignature  上一次最后一条消息的轻量签名（判断前缀是否被改写）
```

#### 5.2.2、判定规则

| 情况 | 判定 | 处理 |
|---|---|---|
| 追加 | `size >= lastCount` 且 `messages[lastCount-1]` 的签名 == `lastTailSignature` | 只估算 `messages[lastCount..size-1]` 并累加 |
| 窗口裁剪 | `size < lastCount`，或尾部锚点签名不一致 | 全量重算 |
| 清空 / 重置 | `messages` 为空 | 清缓存，返回 0 |

> `MessageWindowChatMemory` 从头部淘汰消息：长度变短触发全量重算；「淘汰 + 追加」后长度不变时，原最后一条已不在 `lastCount-1` 位置，锚点签名不一致同样触发全量重算，因此不会少算或多算。

#### 5.2.3、实现

`modules/agent/middlewares/context/ContextTokenEstimator.java`（复用框架 `TokenStatsUtil`）：

```java
public final class ContextTokenEstimator {

    private final Map<Object, Cache> caches = new ConcurrentHashMap<Object, Cache>();

    public int estimate(Object memoryId, List<ChatMessage> messages) {
        if (messages == null || messages.isEmpty()) {
            caches.remove(memoryId);
            return 0;
        }
        int size = messages.size();
        Cache cache = caches.get(memoryId);

        // 首次 / 窗口裁剪（变短）/ 前缀被改写（尾部锚点不一致） -> 全量重算
        if (cache == null
                || size < cache.lastCount
                || !signature(messages.get(cache.lastCount - 1)).equals(cache.lastTailSignature)) {
            int total = TokenStatsUtil.estimateTotalTokens(messages);
            caches.put(memoryId, new Cache(size, total, signature(messages.get(size - 1))));
            return total;
        }

        // 追加场景：只估算新增尾部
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
        return message.type() + ":" + (text == null ? 0 : text.length())
                + ":" + (text == null ? 0 : text.hashCode());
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
```

接入点（`ContextUsageMiddleware.beforeModelCall`）：

```java
int tokens = tokenEstimator.estimate(context.getMemoryId(), request.messages());
context.putExtension(EXT_CONTEXT_TOKENS, tokens);
```

`afterModelCall` 只读取 `EXT_CONTEXT_TOKENS` 随事件推送，不再重复统计。

#### 5.2.4、缓存生命周期与性能

| 时机 | 处理 |
|---|---|
| 会话删除 | `evict(memoryId)` |
| memory 清空 | `messages` 为空时自动清理 |
| 应用重启 | 内存缓存丢失，首轮自动全量重算（可接受） |
| 跨提问 | 同一 `memoryId` 的 memory 从 SQLite 解码但内容一致，锚点匹配可继续增量 |

| 项 | 全量统计 | 增量统计 |
|---|---|---|
| 文本估算 | 每轮 O(历史总长度) | 每轮 O(新增消息长度) |
| memory 读取 | 额外一次 SQLite 解码 | 0 次（复用 `ChatRequest.messages()`） |
| 消息遍历 | 每轮 N 条 | 每轮增量 ΔN 条 + O(1) 锚点校验 |

线程安全：按 `memoryId` 分片；同一会话通常单流执行；`Cache` 为不可变对象，整体替换。

### 5.3、注册中间件

在 `AgentRuntimeService.build()` 的中间件链中追加（建议放在 `sessionLifecycleMiddleware` 之后）：

```java
.middleware(streamingMiddleware)
.middleware(sessionLifecycleMiddleware)
.middleware(new ContextUsageMiddleware(
        streamingMiddleware, sessionLifecycleMiddleware, new ContextTokenEstimator()))
.middleware(new ExecutionMemorySnapshotMiddleware(executionMemoryMapper))
.middleware(new DesktopTraceMiddleware(traceCollector))
```

说明：

1. `beforeModelCall` / `afterModelCall` 的返回值原样透传，不影响主流程。
2. `publish` 走当前会话的 SSE；`collectEvent` 写入 message events，供历史重放。
3. 不在 `onStop` 再推一次，避免与最后一轮的 `afterModelCall` 重复。
4. 会话删除时调用 `evictSession(memoryId)` 释放累计状态（可选）。

### 5.4、并行/重试/流式边界

| 场景 | 行为 |
|---|---|
| 流式调用 | `afterModelCall` 在完整响应到达后触发，推一次；不逐 token |
| 模型重试 | `afterModelCall` 只在最终成功后触发；`roundInputTokens/roundCachedTokens` 取最终响应，累计只加一次 |
| 模型异常 | 无 `tokenUsage`，不推送上下文事件（错误由现有 `error` 事件表达） |
| HITL 恢复续流 | 恢复后仍会进入新的模型调用，正常触发；`questionRound` 若缺失则为 0（可接受） |
| `roundInputTokens = 0` | `cacheUsedPercent` 沿用会话累计值；无累计时记 0 |
| 窗口裁剪 | 增量估算的锚点检测会触发全量重算，保证 `tokens` 准确 |

---

## 六、前端对接

### 6.1、事件解析工具

新增 `agentforge-desktop-ui/src/utils/contextUsageEvent.js`：

```js
export function isContextUsageEvent(event) {
  return Boolean(event && event.event === 'context' && event.type === 'usage')
}

export function extractContextUsage(event) {
  const content = event && event.content
  if (!content || typeof content !== 'object') return null
  const tokens = Number(content.tokens ?? content.inputTokens)
  if (!Number.isFinite(tokens)) return null
  const percent = Number(content.cacheUsedPercent)
  return {
    tokens: Math.max(0, Math.round(tokens)),
    cacheUsedPercent: Number.isFinite(percent) ? Math.max(0, Math.min(100, percent)) : 0,
    step: Number(content.step) || 0
  }
}
```

### 6.2、实时事件处理

在 `ChatWorkbench.handleEvent()` 中前置分支：

```js
if (isContextUsageEvent(event)) {
  const usage = extractContextUsage(event)
  if (usage) {
    answer.contextUsage = usage
    this.contextUsage = usage   // 可选：便于直接绑定
  }
  return
}
```

在 `resetSession` / 新建会话时清空 `contextUsage`。

### 6.3、历史重放

在 `sessionReplay.js` 的 `switch (event.event)` 增加：

```js
case 'context':
  if (isContextUsageEvent(event)) {
    const usage = extractContextUsage(event)
    if (usage) message.contextUsage = usage
  }
  break
```

### 6.4、取最近一次上下文

在 `ChatWorkbench` 增加计算属性：

```js
latestContextUsage() {
  for (let i = this.messages.length - 1; i >= 0; i -= 1) {
    const message = this.messages[i]
    if (message && message.contextUsage) return message.contextUsage
  }
  return this.contextUsage || null
}
```

> 与现有 `latestTodoPlan` 的扫描方式一致；切换会话后自然读取该会话最近一次事件。

### 6.5、面板展示

`PlanSidePanel.vue` 去掉写死的 `contextTokens` / `contextUsed`，改为 props：

```js
props: {
  state: { type: Object, default: null },
  showContext: { type: Boolean, default: false },
  contextUsage: { type: Object, default: null }
}
```

展示：

```html
<div v-if="showContext" v-show="open" class="plan-context">
  <button class="plan-context-head" ...>上下文</button>
  <div v-show="contextOpen" class="plan-context-body">
    <div class="plan-context-line">{{ formattedTokens }} tokens</div>
    <div class="plan-context-line">{{ formattedCacheUsed }} cache used</div>
  </div>
</div>
```

```js
computed: {
  formattedTokens() {
    const raw = this.contextUsage && Number(this.contextUsage.tokens)
    const value = Number.isFinite(raw) ? Math.max(0, Math.round(raw)) : 0
    return value.toLocaleString('en-US')   // 无事件时默认 0 tokens
  },
  formattedCacheUsed() {
    const raw = this.contextUsage && Number(this.contextUsage.cacheUsedPercent)
    const value = Number.isFinite(raw) ? Math.max(0, Math.min(100, raw)) : 0
    return `${Math.round(value)}%`         // 无事件时默认 0%
  }
}
```

`ChatWorkbench` 传参：

```html
<PlanSidePanel
  v-if="planPanelVisible"
  :state="latestTodoPlan"
  :show-context="showContextPanel"
  :context-usage="latestContextUsage"
/>
```

> 是否展示仍由系统配置 `showContextPanel` 控制；数值来自事件，不再写死。

---

## 七、时序

```text
用户提问
  └─ ReAct Loop step=1
        ├─ onPartialResponse / onPartialThinking  (流式文本)
        ├─ 模型完成 afterModelCall
        │     └─ ContextUsageMiddleware
        │           ├─ 计算 tokens / cacheUsed
        │           ├─ publish context/usage  -> SSE -> 页面刷新上下文
        │           └─ collectEvent          -> events 落库
        ├─ 工具执行
  └─ ReAct Loop step=2
        └─ ... 再次推送最新上下文
  └─ onStop -> resp_end
```

同一 `questionRound` 内会收到多条 `context/usage`，前端始终展示最后一条（即当前上下文大小）。

---

## 八、验证方案

### 8.1、后端

1. 发起一次带工具调用的对话：
   - 每轮模型完成应各产生一条 `context/usage`；
   - `content.tokens` 等于该轮 `ChatResponse.tokenUsage().inputTokens()`；
   - `cacheUsedPercent` 等于 `cachedTokens / inputTokens * 100`（四舍五入）。
2. 检查 message events 表：`event_type` 含 `context`，可在历史重放中还原。
3. 模型异常/重试：不产生错误数据，主流程返回正常。

### 8.2、前端

1. 对话过程中「上下文」区块随每轮模型完成更新；
2. `tokens` 千分位展示（`152,336`），`cache used` 百分比展示（`0%`）；
3. 切换到历史会话时，展示该会话最近一次上下文；
4. 关闭系统配置「显示上下文面板」时，区块不展示。

### 8.3、建议单测

| 测试 | 断言 |
|---|---|
| `AgentContextUsageProcessorTest` | event/type/content 正确 |
| `ContextUsageMiddlewareTest` | 给定 TokenUsage 计算正确、异常不影响返回 |
| 前端 `contextUsageEvent` | 解析合法/非法事件、边界值 clamp |

---

## 九、改动清单

| 类型 | 文件 |
|---|---|
| 修改 | `modules/agent/protocal/enums/AgentStreamEventEnums.java`（新增 `CONTEXT` / `USAGE`） |
| 新增 | `modules/agent/protocal/processor/AgentContextUsageProcessor.java`（与其它 processor 同包） |
| 新增 | `modules/agent/middlewares/context/ContextUsageMiddleware.java` |
| 新增 | `modules/agent/middlewares/context/ContextTokenEstimator.java` |
| 修改 | `modules/agent/runtime/AgentRuntimeService.java`（注册中间件） |
| 新增 | `agentforge-desktop-ui/src/utils/contextUsageEvent.js` |
| 修改 | `agentforge-desktop-ui/src/pages/workbench/ChatWorkbench.vue`（事件处理 + 计算属性 + 传参） |
| 修改 | `agentforge-desktop-ui/src/utils/sessionReplay.js`（重放还原） |
| 修改 | `agentforge-desktop-ui/src/components/PlanSidePanel.vue`（props 驱动展示） |

---

## 十、风险与后续

| 项 | 说明 |
|---|---|
| 供应商口径差异 | 不同厂商 `cachedTokens` 与 `inputTokens` 的包含关系可能不同；首版按 `cached/input` 展示，后续可按 provider 归一化。 |
| 上下文上限未知 | 首版不展示「已用 / 上限」；后续可在模型配置中补充 contextWindow，再展示进度条。 |
| 事件数量 | 每轮 Loop 一条，远小于逐 token；无需采样。 |
| 历史兼容 | 老会话 events 中无 `context` 事件时，面板显示 `—` / `0%`，不影响其它功能。 |
| 与 Trace 的关系 | Trace 记录完整运行快照；Context Usage 是轻量实时展示事件，两者独立，互不依赖。 |
