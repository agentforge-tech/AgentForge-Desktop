# Xinference 协议支持与上游协议模板化设计

> 所属：AgentForge Desktop 核心后台管理系统
>
> 模块：`agentforge-desktop-manage/agentforge-desktop-backend/agentforge-desktop-gateway` + `agentforge-desktop-backend-server`
>
> 关联文档：[网关模块设计.md](../网关模块设计.md)、[模型分组请求策略优化.md](../模型分组请求策略优化/模型分组请求策略优化.md)、[统一模型渠道后台数据库表结构.md](../../../统一模型渠道后台数据库表结构.md)
>
> 基准：JDK 8 · Spring Boot 2.7.18 · MyBatis · MySQL 8.0 · 单实例部署（后台管理与网关同进程、不同前缀）
>
> 更新日期：2026-12-22
>
> 状态：设计稿（待评审）

---

## 1. 背景与问题

### 1.1 需求来源

需要把自建的 **Xinference** 推理服务作为一种上游渠道接入网关，供桌面端内置模型使用。Xinference 的 Chat Completions 与 OpenAI 兼容（同路径 `/chat/completions`、同 `Authorization: Bearer` 鉴权），理论上只需在渠道协议枚举里加一个值即可。

但实际联调发现**仅加枚举值不足以跑通**，暴露了两个层面的问题：

| 层面 | 问题 | 现象 |
| --- | --- | --- |
| 协议适配 | Xinference 部署默认开启「深度思考」 | 正文被写进 `reasoning_content`、`content` 恒为空；桌面端只显示「深度思考」，回复正文空白 |
| 协议适配 | 流式下 `reasoning_effort: off` 会让服务端直接报错 | 想关思考却把请求打挂，只能靠 `chat_template_kwargs.enable_thinking=false` |
| 工程结构 | 协议差异以 `if (isAnthropic) ... else ...` 分散在转发链路 | 本次新增协议需同步改 5 处，漏一处即线上故障（见 §1.2） |
| 运维语义 | 渠道配置错误（密钥错/模型名错）参与熔断 | 一次 401 把渠道熔断 30s，后续请求全返回 `503 暂无可用渠道`，把**配置问题伪装成容量问题** |

### 1.2 现状代码的实际分支点

主流程 `GatewayService.chat()`（`agentforge-desktop-gateway/.../service/GatewayService.java`）中，与协议强相关的分支共有 5 处：

```
GatewayService.java:262   boolean anthropic = UpstreamUtil.isAnthropic(channel.getProtocol());
GatewayService.java:263   if (stream && !anthropic) { 补 stream_options.include_usage }
GatewayService.java:268   if (anthropic) { upstream = AnthropicCodecUtil.request(...) }
GatewayService.java:275   url = apiRoot(baseUrl) + UpstreamUtil.chatPath(protocol)
GatewayService.java:277   headers = UpstreamUtil.authHeaders(protocol, key)
GatewayService.java:323   if (anthropic) { usage=...; result = AnthropicCodecUtil.response(...) }
                       :326   else { 校验 choices 非空；result.put("model", code) }
GatewayService.java:340   stream(..., anthropic, ...)            // 流式透传 / 转 chunk
GatewayService.java:376   if (anthropic && stream_options.include_usage) { 补发 usage 帧 }
```

而 `stream()` 内部（`:545`）又重复了一遍同样的 `if (!anthropic) ... else ...` 分支。

**问题不是「代码不好看」，而是「新增协议的正确性靠人肉记忆」**：新增一种协议必须同时改到「路径、鉴权头、请求改写、非流式归一、流式帧转换、用量帧补发」六件事，任何一处漏改都不会报编译错，只会在特定组合（如 `stream=true` + 新协议）下出问题。

### 1.3 结论

本次改造做两件事，**一次做完**：

1. **结构侧**：用「策略接口 + 默认模板实现」把六类协议差异收敛到单一扩展点，转发层不再出现协议判断。
2. **能力侧**：以 Xinference 作为第一个「按新范式接入」的协议，落地思考控制与 `reasoning_content` 归位。

> 选 Xinference 作为第一个落地样本，正是因为它与 OpenAI **99% 相同、1% 不同**——最能检验抽象是否「只写差异」。

---

## 2. 设计目标与非目标

### 2.1 目标

| 编号 | 目标 | 验收方式 |
| --- | --- | --- |
| G1 | 新增协议只需新增一个类 + 注册一行，不改 `GatewayService` | 代码评审：`GatewayService` 内无 `isAnthropic`/`XINFERENCE` 字样 |
| G2 | Xinference 渠道可正常对话（流式/非流式），正文不为空 | 连接测试返回正文；流式帧 `content` 有值 |
| G3 | 存量 OpenAI / Anthropic 渠道行为完全不变 | 现有 `PlatformFlowTest` / 回归用例全绿 |
| G4 | 配置类失败不再熔断渠道 | 401 后渠道仍可被选中，错误直接透出 |
| G5 | 计费口径不受字段搬移影响 | `reasoning_content → content` 归位前后 `chars` 一致 |

### 2.2 非目标

- 不实现 Xinference 的原生 Embedding / Rerank / Image 接口，本期只接 Chat Completions。
- 不改对外协议：客户端视角仍只有 OpenAI 口径，**不新增** `/v1/messages` 对外入口。
- 不引入运行时协议插件（SPI/热加载）：协议集合编译期确定，注册表为静态常量。
- 不做 Xinference 集群内多副本间的模型路由（那是渠道层职责，已有路由分组承担）。
- 不改数据库表结构：`af_channel.protocol` 为 `varchar`，无枚举约束，加值不需 DDL。

---

## 3. 方案总览

### 3.1 模式选型：策略 + 模板方法

需求本质是「一组算法（协议），同一契约，可互换，且大部分共享」，这正好落在 GoF 两种模式的组合上：

| 模式 | 在本方案中的角色 | 承担职责 |
| --- | --- | --- |
| **策略（Strategy）** | `UpstreamProtocol` 接口 | 对外定义统一契约，转发层只依赖接口，运行期按 `channel.protocol` 取实现 |
| **模板方法（Template Method）** | `OpenAiUpstreamProtocol` 作为「默认模板」 | 提供标准骨架实现（路径、鉴权、`stream_options`、usage 提取、模型名回写），子类只覆写差异钩子 |

**为什么不是纯策略（三个平级实现）**：

Xinference 与 Anthropic 的差异量级完全不同。

- Anthropic 与 OpenAI **结构级**不同（`messages` 数组 → `content` blocks、`choices` → `content[]`、SSE 事件 → chunk），需要双向编解码，独立实现更清晰。
- Xinference 与 OpenAI **字段级**不同（多两个请求参数、少一个字段位置），若也写成平级全量实现，会产生 **70 行中有 65 行是复制粘贴** 的重复代码——这正是本次要消除的问题。

因此采用：`UpstreamProtocol`（契约）← `OpenAiUpstreamProtocol`（默认模板）+ `AnthropicUpstreamProtocol`（独立实现）；`XinferenceUpstreamProtocol` **继承** 默认模板，只覆写 3 个钩子。

```
                 ┌──────────────────────────────┐
                 │      UpstreamProtocol        │  <<interface>> 策略契约
                 │  code / chatPath / authHeaders│
                 │  prepareRequest              │
                 │  normalizeResponse           │
                 │  normalizeChunk              │
                 │  supportsStreamUsage  (hook) │
                 │  requiresTrailingUsage(hook) │
                 │  trailingUsageChunk   (hook) │
                 └───────────▲──────────────────┘
                             │ implements
        ┌────────────────────┼─────────────────────────┐
        │                    │                         │
┌───────┴────────┐  ┌────────┴──────────┐   ┌──────────┴──────────┐
│ OpenAi         │  │ Anthropic         │   │ Xinference          │
│ UpstreamProtocol│  │ UpstreamProtocol  │   │ UpstreamProtocol    │
│ 「默认模板」     │  │ 「独立实现」       │   │ 「继承模板+3钩子」   │
│ 全量骨架实现     │  │ 双向编解码委托      │   │ extends OpenAi      │
└────────────────┘  │ AnthropicCodecUtil │   └──────────▲──────────┘
                    └───────────────────┘              │ extends
                                              ┌────────┴─────────┐
                                              │ 复用：路径/鉴权/   │
                                              │ 用量/模型名回写    │
                                              └──────────────────┘
```

### 3.2 分层落位

新增包 `com.agentforge.backend.modules.gateway.upstream`（位于 `agentforge-desktop-gateway` 模块，与 `util`、`route` 同级）：

```
agentforge-desktop-gateway/src/main/java/com/agentforge/backend/modules/gateway/
├── upstream/                                   # 新增：协议策略包
│   ├── UpstreamProtocol.java                   # 策略契约 + StreamChunk 值对象
│   ├── UpstreamProtocols.java                  # 注册表（协议名 → 实现，含兜底）
│   ├── OpenAiUpstreamProtocol.java             # 默认模板实现
│   ├── AnthropicUpstreamProtocol.java          # Anthropic 实现（委托 AnthropicCodecUtil）
│   └── XinferenceUpstreamProtocol.java         # Xinference 实现（继承默认模板）
├── util/
│   ├── AnthropicCodecUtil.java                 # 不变：仍是纯函数编解码器
│   └── UpstreamUtil.java                       # 增强：Xinference 判定/思考控制/reasoning 归位
├── route/ChannelSelector.java                  # 改：onFailure 增加配置错误维度
└── service/
    ├── GatewayService.java                     # 改：分支 → 策略调用
    └── GatewayUpstreamException.java           # 改：Reason 增加 isConfigurationError()
```

**职责边界**：

| 层 | 负责 | 不负责 |
| --- | --- | --- |
| `GatewayService` | 选道、预扣、调用上游、计量结算、SSE 收尾 | 任何协议结构知识 |
| `upstream/*` | 协议差异（路径/鉴权/请求改写/响应归一/帧转换） | IO、状态、Spring Bean |
| `util/AnthropicCodecUtil` | Anthropic 结构编解码（纯函数） | 何时被调用 |
| `util/UpstreamUtil` | 地址归一、协议判定、无状态改写工具 | 协议选择 |

> 三个协议实现均为**无状态纯对象**，注册表中以单例常量持有，可安全并发复用。

---

## 4. 协议契约设计

### 4.1 接口定义

`UpstreamProtocol` 七个方法，按「链路阶段」划分而非机械 CRUD：

| 方法 | 阶段 | 语义 | 是否有默认实现 |
| --- | --- | --- | --- |
| `code()` | 标识 | 协议编码，对应 `af_channel.protocol` | 无（必须实现） |
| `chatPath()` | 寻址 | 上游 chat 路径，拼在 `apiRoot` 之后 | 无 |
| `authHeaders(apiKey)` | 鉴权 | 鉴权请求头 | 无 |
| `prepareRequest(json, upstream, stream, maxTokens)` | 请求 | 改写转发体，返回实际发送内容 | 无 |
| `normalizeResponse(json, raw, code, id)` | 响应（非流式） | 归一为 OpenAI `chat.completion` | 无 |
| `normalizeChunk(json, chunk, code, id, toolIndex)` | 响应（流式） | 归一为 OpenAI `chat.completion.chunk` | 无 |
| `supportsStreamUsage()` | 能力声明 | 是否支持 `stream_options.include_usage` | 默认 `true` |
| `requiresTrailingUsage(requestPayload)` | 收尾 | 是否需网关补发用量帧 | 默认 `false` |
| `trailingUsageChunk(json, code, id, usageNode)` | 收尾 | 构造补发帧 | 默认标准帧 |

**设计取舍说明**：

1. `prepareRequest` 接收**已改写模型名的请求体副本**并就地修改，返回最终体。允许返回新对象（Anthropic 需要整体重建结构），因此不能声明为 `void`。
2. `maxTokens` 入参看似只为 Anthropic 服务（其 `max_tokens` 必填），但保留在通用签名里，避免未来新协议再加参数导致接口变更。
3. `supportsStreamUsage()` 与 `requiresTrailingUsage()` 拆成两个方法，因为二者**不是同一件事**：
   - `supportsStreamUsage=false` 表示「上游不吃这个开关」（Anthropic）；
   - `requiresTrailingUsage=true` 表示「网关必须补一帧」（Anthropic 的补偿动作）。
   - OpenAI 家族两者分别为 `true` / `false`（开关可用、无需补偿）。
   - 拆开的好处：将来若出现「接受开关但不会回 usage」的上游，只需覆写 `requiresTrailingUsage`，不必动 `supportsStreamUsage`。

### 4.2 `StreamChunk` 值对象

流式帧归一结果用一个不可变值对象承载，避免 `Object[]` 或出参地狱：

| 字段 | 类型 | 语义 |
| --- | --- | --- |
| `outgoing` | `ObjectNode` | 需下发的帧；`null` = 本帧不转发（如 Anthropic `ping`） |
| `usage` | `Map<String,Object>` | 本帧携带的用量；`null` = 无 |
| `usageMerge` | `boolean` | `true`=合并到已有 usage（`message_delta`）；`false`=整体覆盖（`message_start`） |
| `chars` | `long` | 本帧新增输出字符数，用于 token 估算与计费 |
| `done` | `boolean` | 上游已声明流结束 |
| `toolIndex` | `int` | 工具调用序号（**跨帧状态**，由调用方回传下一帧） |

静态工厂：`of(...)` 正常结果、`skip(toolIndex)` 跳过帧。

> `toolIndex` 是唯一需要调用方持有状态的字段。它必须留在上层循环（`stream()` 的局部变量），不能进协议对象——否则协议实现就有状态，不能做无状态单例。

### 4.3 注册表与兜底策略

`UpstreamProtocols` 为 `final` 工具类，静态 `LinkedHashMap` 注册，`unmodifiableMap` 冻结：

```java
public static UpstreamProtocol of(String protocol) {
    if (protocol == null || protocol.trim().isEmpty()) return FALLBACK;      // → OpenAI
    UpstreamProtocol found = REGISTRY.get(protocol.trim().toUpperCase(Locale.ROOT));
    return found == null ? FALLBACK : found;
}
```

**三条约定**：

1. **大小写/空白不敏感**：`" anthropic "` → `ANTHROPIC`。库里的历史数据常有人工录入痕迹，不应因大小写导致渠道不可用。
2. **未知协议兜底 OpenAI**：与改造前 `isAnthropic(...)==false` 的隐式行为**完全一致**，保证存量渠道零影响。这是有意的向后兼容，不是疏漏。
3. **`supportedCodes()` 对外暴露**：管理端协议下拉、联调文档以此为准，避免前端硬编码与后端漂移。

---

## 5. 三种协议的实现对照

### 5.1 差异矩阵

| 维度 | OpenAI（默认模板） | Anthropic（独立实现） | Xinference（继承模板） |
| --- | --- | --- | --- |
| chat 路径 | `/chat/completions` | `/messages` | `/chat/completions`（同模板） |
| 鉴权头 | `Authorization: Bearer k` | `x-api-key: k` + `anthropic-version: 2023-06-01` | `Authorization: Bearer k`（同模板） |
| 请求改写 | 补 `stream_options.include_usage` | 整体结构转换（system 折叠、content blocks） | 模板改写 + **关闭思考** |
| 非流式归一 | 回写 `model` | content/tool_use → `choices` | 模板 + **reasoning 归位** |
| 流式归一 | 透传 + `model` 回写 | 事件 → chunk | 模板 + **reasoning 归位** |
| `supportsStreamUsage` | `true` | `false` | `true`（同模板） |
| `requiresTrailingUsage` | `false` | `stream_options.include_usage` 为真时 `true` | `false`（同模板） |
| 代码来源 | 100% 自写 | 委托 `AnthropicCodecUtil` | **3 个 `@Override`，约 40 行** |

> 最后一列是本方案的核心收益：新增 Xinference 的全部代码量 ≈ 40 行，且**没有一行重复**路径/鉴权/用量逻辑。

### 5.2 默认模板（OpenAiUpstreamProtocol）

不是抽象类，而是可直接实例化的完整实现——因为 OpenAI 协议本身就是「默认行为」，兜底场景需要它可用。

```java
@Override
public ObjectNode prepareRequest(ObjectMapper json, ObjectNode upstream, boolean stream, int maxTokens) {
    if (stream) {
        upstream.with("stream_options").put("include_usage", true);  // 便于精确计量
    }
    return upstream;
}

@Override
public StreamChunk normalizeChunk(ObjectMapper json, JsonNode chunk, String code, String id, int toolIndex) {
    if (!(chunk instanceof ObjectNode)) return StreamChunk.skip(toolIndex);
    ObjectNode outgoing = (ObjectNode) chunk;
    Map<String, Object> usage = null;
    JsonNode usageNode = outgoing.get("usage");
    if (usageNode != null && !usageNode.isNull()) usage = TokenUtil.toMap(json, usageNode);
    long chars = TokenUtil.outputChars(chunk);
    outgoing.put("model", code);          // 对客户端还原为请求侧模型名，不泄漏上游模型名
    return StreamChunk.of(outgoing, usage, false, chars, false, toolIndex);
}
```

**为什么用具体类而非抽象类做模板**：若 OpenAI 为 `abstract`，则兜底策略必须另造一个「空实现」，反而多一层。具体类 + 子类覆写，语义更直白。

### 5.3 Anthropic 实现

结构差异由既有 `AnthropicCodecUtil`（纯函数、无 IO/无状态）承担，`AnthropicUpstreamProtocol` 只做「接线」：

| 方法 | 实现 |
| --- | --- |
| `prepareRequest` | `AnthropicCodecUtil.request(json, upstream, maxTokens)` |
| `normalizeResponse` | `AnthropicCodecUtil.response(json, raw, code, id)` |
| `normalizeChunk` | `AnthropicCodecUtil.convertStreamEvent(...)` → 映射为 `StreamChunk` |
| `supportsStreamUsage` | `false`（Anthropic 不接受 `stream_options`） |
| `requiresTrailingUsage` | `payload.stream_options.include_usage == true` |

**关键顺序约束**：非流式场景下，`usage` 必须**先**从上游原始结构取出，**再**做归一化——因为 `AnthropicCodecUtil.response()` 会把 `input_tokens/output_tokens` 改写为 OpenAI 口径并可能丢失 `cache_read_input_tokens` 等成本信息。既有代码 `:323-325` 已遵守该顺序，改造后由 `GatewayService` 统一保证（见 §7.2），不再由协议实现各自维护。

### 5.4 Xinference 实现（本次重点，见 §6）

---

## 6. Xinference 专项设计

### 6.1 为什么 Xinference 需要特殊处理

Xinference 本身是 OpenAI 兼容的推理服务框架，问题出在**它背后的推理引擎**：

| 现象 | 根因 |
| --- | --- |
| 正文空白，只有「深度思考」 | llama.cpp + 带思考模板的 GGUF 模型（如 Qwen3 / DeepSeek-R1 系列）默认把生成内容放进 `reasoning_content`，`content` 恒为空 |
| `reasoning_effort: off` 流式报错 | 部分引擎版本未实现该参数在流式路径的处理，直接 400 |
| 只有 `chat_template_kwargs.enable_thinking=false` 生效 | 该参数直接透传给 chat template，是引擎层的「真正开关」 |

> 结论：**不能靠「让用户自己在模型侧关掉思考」**——桌面端用户不感知上游部署细节，网关必须自己收敛。

### 6.2 请求侧：双层关闭思考

`UpstreamUtil.applyXinferenceThinking(payload, true)`：

```java
if (!payload.hasNonNull("reasoning_effort")) payload.put("reasoning_effort", "off");
ObjectNode kwargs = (payload.get("chat_template_kwargs") instanceof ObjectNode)
        ? (ObjectNode) payload.get("chat_template_kwargs")
        : payload.putObject("chat_template_kwargs");
if (!kwargs.hasNonNull("enable_thinking")) kwargs.put("enable_thinking", false);
```

**四条设计约定**：

1. **双层下注**：`reasoning_effort` 覆盖支持该参数的引擎，`chat_template_kwargs.enable_thinking` 覆盖 llama.cpp 类引擎。任一失效仍有兜底。
2. **就地修改、只补缺省**：网关对请求体是透传语义，`hasNonNull` 判断保证**调用方显式传入的思考参数优先级更高**——不静默覆盖上游已支持的显式配置。
3. **不重建对象**：避免丢失 `ChatCompletionReq` 通过 `@JsonAnySetter` 保留的未知字段（`upstream` 是 `req.deepCopy()`，重建会切断透传链）。
4. **探活同样注入**：`ChannelServiceImpl.chatTest()` 走独立请求构造，必须显式调用，否则「连接测试成功但正文为空」——典型的假成功（§8.2）。

### 6.3 响应侧：`reasoning_content` 归位

`UpstreamUtil.relocateXinferenceReasoning(node)` 遍历 `choices[].delta` 与 `choices[].message`：

```
reasoning 非空文本 && content 为空/null/非文本/空串  →  content := reasoning; reasoning_content := null
否则                                                →  原样保留
```

**五条边界**：

| 边界 | 处理 | 理由 |
| --- | --- | --- |
| `content` 已有正文 | 不动 | 避免覆盖正常内容；思考内容保留在 `reasoning_content`（桌面端可正常渲染思考区） |
| `reasoning_content` 为空/非文本 | 不动 | 无内容可搬 |
| `choices` 不存在或非数组（如纯 usage 帧） | 直接返回 | usage 帧结构不同，不能按 choice 处理 |
| `choice` 非对象（数组里混入 null） | 跳过该 choice | 防御脏数据，不因单条异常丢整帧 |
| 流式增量与全量 message | **同一套逻辑** | 两个结构的字段名一致，无需分支 |

**计费口径保护**（易错点，必须显式说明）：

`XinferenceUpstreamProtocol.normalizeChunk()` 的调用顺序是 **先 `super.normalizeChunk()` 统计 `chars`，再归位**。

```
chars 由 TokenUtil.outputChars(chunk) 统计：content + reasoning_content + reasoning + tool_calls.arguments
→ 若先归位再统计：仍计入 reasoning 搬过来的文本，但 reasoning_content 被置 null，二者不重复计数，结果一致
→ 但若将来 TokenUtil 口径调整（如分别计价 reasoning），顺序就变得关键
→ 因此锁定「先统计、后归位」，让计费口径与字段搬移解耦（G5）
```

### 6.4 Base URL 归一

Xinference 默认监听 `http://host:9997`，`apiRoot()` 的既有规则（未以 `/vN` 结尾则补 `/v1`）已覆盖：

| 渠道配置 | 实际请求 |
| --- | --- |
| `http://172.16.122.66:9997` | `http://172.16.122.66:9997/v1/chat/completions` |
| `http://172.16.122.66:9997/` | 同上 |
| `http://172.16.122.66:9997/v1` | 同上（原样保留） |
| `http://172.16.122.66:9997/v4` | `.../v4/chat/completions`（自定义 API 版本不覆盖） |

> 无需为 Xinference 增加特例：它遵循 `/v1` 约定。

---

## 7. 转发层改造（GatewayService）

### 7.1 改动清单

| 位置 | 改造前 | 改造后 |
| --- | --- | --- |
| `:262` | `boolean anthropic = UpstreamUtil.isAnthropic(...)` | `UpstreamProtocol protocol = UpstreamProtocols.of(channel.getProtocol())` |
| `:263-270` | `if (stream && !anthropic)` + `if (anthropic)` 两段 | `upstream = protocol.prepareRequest(json, upstream, stream, (int) max)` |
| `:273-279` | `UpstreamUtil.chatPath(protocol)` / `authHeaders(protocol, key)` | `protocol.chatPath()` / `protocol.authHeaders(key)` |
| `:322-333` | `if (anthropic) {...} else {...}` | `usage = toMap(raw.usage)` → `protocol.normalizeResponse(...)` → 统一校验 `choices` |
| `:340` | `stream(body, response, anthropic, code, id)` | `stream(body, response, protocol, code, id)` |
| `:376-394` | `if (anthropic && stream_options.include_usage)` | `if (protocol.requiresTrailingUsage(req))` |
| `stream()` `:545-574` | 内部再分 `anthropic` / 非 anthropic 两支 | `protocol.normalizeChunk(...)` 单一路径 |

### 7.2 归一化后的统一顺序（关键不变量）

非流式分支改造后为：

```java
result = (ObjectNode) parsed;
// 用量必须取自上游原始结构：Anthropic 归一后会改写 usage 字段
usage = TokenUtil.toMap(json, result.get("usage"));
result = protocol.normalizeResponse(json, result, code, requestId);
if (!result.path("choices").isArray() || result.path("choices").isEmpty()) {
    throw GatewayUpstreamException.protocol(requestId, parsed);
}
```

**三条不变量**：

1. **usage 先行**：在 `normalizeResponse` 之前取，保护上游原始成本字段。
2. **choices 校验后置**：改造前 OpenAI 分支校验、Anthropic 分支不校验（因其结构本就无 `choices`）；改造后统一在归一化之后校验，语义从「上游是否返回 choices」升级为「**归一化后是否产出可用结果**」——对 Anthropic 而言是**新增了一层保护**（原本空 content 会静默返回空回复）。
3. **错误上报用 `parsed`（原始帧）而非 `result`**：`GatewayUpstreamException.protocol()` 要从原始结构里读 provider 错误码，归一化后的结构已丢失该信息。

### 7.3 流式循环改造

```java
while ((line = reader.readLine()) != null) {
    ...
    UpstreamProtocol.StreamChunk chunk = protocol.normalizeChunk(json, node, code, id, toolIndex);
    toolIndex = chunk.toolIndex;
    if (chunk.usage != null) { chunk.usageMerge ? merge : replace; }
    chars += chunk.chars;
    if (chunk.done) done = true;
    if (chunk.outgoing == null) {
        if (done) break;      // ← 结束帧可能"无可转发内容"（如 Anthropic message_stop）
        continue;             // ← 跳过帧（ping）
    }
    write("data: " + chunk.outgoing + "\n\n");
    if (done) break;
}
```

**这里修掉了一个既有缺陷**：改造前 Anthropic 分支是

```java
if (streamEvent.outgoing == null) continue;   // ← 若该帧同时是结束帧，continue 会吞掉 done 后的 break
outgoing = streamEvent.outgoing;
done = streamEvent.done;
```

`continue` 在 `outgoing == null` 时直接回到循环头，**跳过了 `done` 判断**。若上游把「结束」与「无可转发内容」放在同一帧（`message_stop` 就属于此类），`done` 虽已被赋值但循环不在该点退出，只能依赖后续 `readLine()` 返回 `null` 才结束——一旦上游在 `message_stop` 后不再关闭连接，就会**挂住直到超时，然后被判为 `INCOMPLETE_STREAM` 并退款**。

改造后 `done` 先赋值、再判空，`chunk.outgoing == null && done` 直接 `break`，语义正确。

### 7.4 `stream()` 签名简化

`boolean anthropic` 参数替换为 `UpstreamProtocol protocol`。同时更新方法注释：协议转换不再由 `AnthropicCodecUtil` 直接承担，而是「按策略对象归一」。

---

## 8. 失败分类与熔断语义

### 8.1 问题：配置错误被误判为健康问题

**现象**：管理员填错密钥 → 上游 401 → `AUTHENTICATION_FAILED` → `isRetryable()=true` → 换道重试 → 所有渠道都 401 → 渠道逐个熔断 30s → 用户侧看到 `503 暂无可用渠道`。

**代价**：真正的「密钥错了」被掩盖成「容量不足」，排查要从网关日志翻到上游错误体，且熔断期内渠道**连正确请求也接不了**。

### 8.2 设计：配置类错误不参与熔断

`Reason` 增加分类：

| 分类 | Reason | 是否熔断 | 是否重试 |
| --- | --- | --- | --- |
| 配置类 | `AUTHENTICATION_FAILED`、`PERMISSION_DENIED`、`MODEL_NOT_FOUND`、`ENDPOINT_OR_MODEL_NOT_FOUND`、`INVALID_REQUEST` | **否** | 是（可切到配置正确的渠道） |
| 健康类 | `TIMEOUT`、`CONNECTION_FAILED`、`RATE_LIMITED`、`UPSTREAM_UNAVAILABLE`、`QUOTA_EXCEEDED`、`INVALID_RESPONSE`、`RESPONSE_INTERRUPTED` | 是 | 是 |
| 不重试 | `CONTEXT_TOO_LONG`、`INCOMPLETE_STREAM`、`HTTP_ERROR`、`GATEWAY_FAILURE` | 是 | 否 |

**为什么「配置错误仍要重试」**：同一分组下多条渠道各用不同密钥/模型名，A 渠道密钥错不代表 B 渠道不可用。重试价值仍在，只是**不能污染健康度**。

**为什么 `QUOTA_EXCEEDED` 归健康类**：额度耗尽意味着该渠道短期内确实无法提供服务，熔断可避免持续无效打击，符合健康度语义。

`ChannelSelector.onFailure` 签名扩为 4 参：

```java
public void onFailure(RouteContext ctx, RouteDecision decision, String reason, boolean configurationError) {
    // 配置类错误（密钥错/模型名错）不熔断：否则下一次请求会变成「暂无可用渠道」，
    // 把可定位的配置问题掩盖成容量问题。
    if (!configurationError) {
        health.onFailure(decision.getChannel().getId(), CHANNEL_COOLDOWN_MS);
    }
    if (decision.getAffinityKey() != null) {
        affinity.removeIfBound(decision.getAffinityKey(), decision.getChannel().getId());
    }
    ...
}
```

> 注意：**亲和绑定仍会解除**。配置错了也应切断粘性，避免同一会话持续命中同一错误渠道。

---

## 9. 渠道管理与前端

### 9.1 后端协议校验放开

`ChannelServiceImpl.save()`：

```java
// 改造前
state(channel.getProtocol(), "OPENAI", "ANTHROPIC");
// 改造后
state(channel.getProtocol(), "OPENAI", "ANTHROPIC", "XINFERENCE");
```

`state()` 为 `BusinessSupport` 的枚举校验工具，参数即白名单。

> 建议后续改为 `UpstreamProtocols.supportedCodes()` 动态校验，彻底消除「新增协议要改两处」的隐患（见 §12）。

### 9.2 连接测试注入关闭思考

`ChannelServiceImpl.chatTest()` 在构造探活请求后：

```java
// Xinference 部署常默认开启思考，正文会被放进 reasoning_content 导致探活拿不到内容
if (UpstreamUtil.isXinference(channel.getProtocol())) {
    UpstreamUtil.applyXinferenceThinking(body, true);
}
```

`chatTest()` 的请求体是**独立构造**的（不复用 `GatewayService` 的组装逻辑），因此必须显式调用；否则会出现「测试通过但正文为空」的假成功——因为探活只判断 HTTP 2xx 与 `choices[0].message.content`，而 Xinference 未关思考时 content 为空。

> 这里保留 `isXinference` 判断而非走 `UpstreamProtocols.of(...).prepareRequest(...)`，是因为 `chatTest` 需要「探活专用」的请求体形状（`stream=false`、`max_tokens` 收窄到 64），与转发体不同源。属于有意的例外，不是抽象泄漏。

### 9.3 前端

| 文件 | 改动 |
| --- | --- |
| `src/views/channels/index.vue` | 协议下拉增加 `{ value: "XINFERENCE", label: "Xinference" }` |
| `src/views/modelGroups/index.vue` | 绑定渠道列表的协议展示由二元三元表达式改为映射（避免出现 `XINFERENCE` 被显示成「OpenAI 兼容」） |

改造前：

```vue
{{ row.protocol === "ANTHROPIC" ? "Anthropic" : "OpenAI 兼容" }}
```

改造后建议抽公共映射（放 `src/utils/options.js` 或组件内 computed），三值覆盖，未知值显示原值：

```js
const PROTOCOL_LABELS = { OPENAI: "OpenAI 兼容", ANTHROPIC: "Anthropic", XINFERENCE: "Xinference" };
label = PROTOCOL_LABELS[row.protocol] || row.protocol || "-";
```

---

## 10. 端到端时序

### 10.1 Xinference 流式请求

```
桌面端                GatewayService           UpstreamProtocols     Xinference 实现        上游 Xinference
  │  POST /v1/chat        │                        │                     │                      │
  │  stream=true          │                        │                      │                      │
  ├──────────────────────>│                        │                      │                      │
  │                       │ 选道 → channel.protocol=XINFERENCE               │                      │
  │                       ├───────────────────────>│ of("XINFERENCE")     │                      │
  │                       │<───────────────────────┤ XinferenceUpstream…  │                      │
  │                       │                        │                      │                      │
  │                       ├── prepareRequest ────────────────────────────> │                      │
  │                       │     补 stream_options.include_usage            │                      │
  │                       │     补 reasoning_effort=off                    │                      │
  │                       │     补 chat_template_kwargs.enable_thinking=false                     │
  │                       │<─────────────────────────────────── upstream 体 │                      │
  │                       ├── chatPath() = /chat/completions ──────────────────────────────────────>│
  │                       ├── authHeaders(key) = Bearer ─────────────────────────────────────────>│
  │                       │                        │                      │                      │
  │                       │<──────────────────────────── SSE data 帧 ────────────────────────────┤
  │                       ├── normalizeChunk ─────────────────────────> │                      │
  │                       │     super: usage/chars/model 回写            │                      │
  │                       │     relocate: reasoning_content → content    │                      │
  │                       │<──────────────── StreamChunk ────────────────┤                      │
  │<── data: {choices:[{delta:{content:"你好"}}]} ────────────────────────┤                      │
  │  ...                  │                        │                      │                      │
  │                       ├── 计量结算 → 转发 usage 帧 + [DONE]            │                      │
  │<── data: [DONE] ──────┤                        │                      │                      │
```

### 10.2 配置错误的熔断行为对比

```
场景：分组内有 C1（密钥错）、C2（正常），用户连续请求

改造前：
  请求1 → 选C1 → 401 → C1熔断30s → 换C2 → 成功
  请求2 → C1不可用 → 选C2 → 成功
  若C2也不可用 → 503 暂无可用渠道（真实原因是密钥错，被隐藏）

改造后：
  请求1 → 选C1 → 401 → 记录配置错误，C1不熔断 → 换C2 → 成功
  请求2 → 优先仍可能选C1（优先级策略下）→ 401 → 换C2 → 成功
         ↑ 代价：每次多一次无效上游调用
         ↑ 收益：错误原因始终可见，运维能立即定位「C1 密钥错」
```

**权衡说明**：这里**优先排障可定位性**而非节省一次上游调用。若希望兼顾，可后续引入「配置错误短冷却」（如 5s），既不错杀也不持续重打——记入演进项（§12）。

---

## 11. 测试与验收

### 11.1 单元测试

| 测试类 | 覆盖点 |
| --- | --- |
| `UpstreamProtocolsTest` | 大小写/空白解析；未知与空协议兜底 OpenAI；`supportedCodes()` 完整性；三协议路径与鉴权头互异；`supportsStreamUsage` 仅 Anthropic 为 false；OpenAI 家族补 `stream_options`；非流式不补；Xinference 分片 reasoning 归位；OpenAI 分片 reasoning **不**归位；usage 捕获；输出字符统计；Anthropic tool_use → tool_calls；`requiresTrailingUsage` 仅 Anthropic；补发帧 `choices=[]`；非流式响应归一 |
| `UpstreamUtilTest` | Xinference 不被判为 Anthropic；四种 Base URL 归一；思考参数注入；显式参数不被覆盖；关闭态不注入；流式/非流式 reasoning 归位；已有正文不覆盖；无 choices 容错 |
| `UpstreamFailureClassificationTest` | 配置类 5 项为 true；健康类为 false；异常对象透出分类；健康注册表冷却/恢复/成功清除/null 渠道不可用 |

### 11.2 集成与回归

| 场景 | 断言 |
| --- | --- |
| 存量 OpenAI 渠道流式 | `stream_options.include_usage=true` 被补；SSE 以 `[DONE]` 结尾；上游模型名不外泄；余额按用量扣减 |
| 存量 Anthropic 渠道流式 | 事件转 chunk；`tool_calls` 出现；`cached_tokens` 出现；末尾补 usage 帧 + `[DONE]` |
| Xinference 非流式 | 正文归位到 `content`；`model` 回写为对外编码 |
| Xinference 流式 | 每帧 `content` 有值；`reasoning_content` 为 null |
| 流未正常结束 | `INCOMPLETE_STREAM` → 502 + 退款 |
| 配置错误（401） | 渠道不进入冷却；下一请求仍可选中该渠道 |

### 11.3 人工验收清单

1. 管理端新建 Xinference 渠道 → 协议下拉可选 → 保存成功。
2. 连接测试：返回正文（非空），耗时符合预期。
3. 拉取模型：`/v1/models` 列表正确。
4. 桌面端用内置模型发起流式对话：正文逐字出现，思考区可选显示。
5. 故意填错密钥：错误提示为「上游渠道鉴权失败」，且**再次请求仍走该渠道**（不出现 `503 暂无可用渠道`）。

---

## 12. 落地清单与影响面

| # | 文件 | 类型 |
| --- | --- | --- |
| 1 | `gateway/upstream/UpstreamProtocol.java` | 新增 |
| 2 | `gateway/upstream/UpstreamProtocols.java` | 新增 |
| 3 | `gateway/upstream/OpenAiUpstreamProtocol.java` | 新增 |
| 4 | `gateway/upstream/AnthropicUpstreamProtocol.java` | 新增 |
| 5 | `gateway/upstream/XinferenceUpstreamProtocol.java` | 新增 |
| 6 | `gateway/util/UpstreamUtil.java` | 增强（+3 方法） |
| 7 | `gateway/service/GatewayService.java` | 改造（6 处分支 → 策略） |
| 8 | `gateway/service/GatewayUpstreamException.java` | 增强（`isConfigurationError`） |
| 9 | `gateway/route/ChannelSelector.java` | 改造（`onFailure` 4 参） |
| 10 | `channel/service/impl/ChannelServiceImpl.java` | 改造（协议白名单 + 探活） |
| 11 | `backend-ui/src/views/channels/index.vue` | 改造（协议选项） |
| 12 | `backend-ui/src/views/modelGroups/index.vue` | 改造（协议展示） |
| 13 | 三个单元测试类 | 新增 |

**兼容性**：

- 数据库：**无 DDL**（`protocol` 为 varchar）。
- API：`/v1/*` 与 `/admin/api/*` 请求/响应结构不变。
- 存量数据：`OPENAI`/`ANTHROPIC` 渠道零迁移。
- `ChannelSelector.onFailure` 签名变更会影响 `GatewayRoutingRegressionTest` 与 `GatewayService` 调用点，需同步更新。

---

## 13. 风险与演进

| 风险 | 影响 | 缓解 |
| --- | --- | --- |
| 未知协议兜底 OpenAI 掩盖配置错误 | 管理员填了 `XINFERENC`（拼错）也被当 OpenAI 用 | 管理端保存时按 `supportedCodes()` 白名单校验（§13.1） |
| Xinference 各引擎思考参数差异 | 某些引擎两个参数都不认 | 归位逻辑已兜底：即便思考没关掉，正文仍能显示 |
| 配置错误不熔断 → 重复无效调用 | 上游配额被无效请求消耗 | 引入配置错误短冷却（§13.1） |
| `RelocateReasoning` 覆盖正常推理展示 | 桌面端无法区分「思考」与「正文」 | 仅在 content 为空时归位；有正文时保留 reasoning |

### 13.1 演进方向

1. **协议白名单动态化**：`ChannelServiceImpl` 的 `state(...)` 改为 `UpstreamProtocols.supportedCodes().contains(protocol)`，让「新增协议」真正只改一个类 + 一行注册（达成 G1 的完整形态）。
2. **配置错误短冷却**：`ChannelHealthRegistry` 增加 `cooldownMs` 分档，配置错误用 5s、健康错误用 30s，兼顾可定位性与上游保护。
3. **思考开关可配**：`af_channel` 增加 `enable_thinking` 字段，允许单个 Xinference 渠道自行决定是否关闭思考（当前为硬编码 `DISABLE_THINKING=true`）。硬编码的理由是：桌面端对话场景下「只有思考没有正文」是纯故障，不存在合理用例。
4. **对外协议扩展**：在策略体系之上再暴露 Anthropic 原生入口 `/v1/messages`，复用同一套 `UpstreamProtocol`（入站协议与出站协议正交）。

---

## 14. 决策记录

| 编号 | 决策 | 备选 | 理由 |
| --- | --- | --- | --- |
| D1 | 策略接口 + 具体类模板（非抽象类） | 抽象基类 + 空实现兜底 | 少一层继承；OpenAI 本身就是默认行为，可实例化即兜底可用 |
| D2 | Xinference 继承 OpenAI 实现 | 三个平级独立实现 | 差异仅 3 个钩子，平级实现会产生 90% 重复代码 |
| D3 | Anthropic 保持独立实现 | 让其继承模板覆写全部方法 | 方法全部覆写时继承只剩耦合，无复用价值 |
| D4 | 未知协议兜底 OpenAI | 抛异常拒绝 | 保持与改造前隐式行为一致，存量渠道零影响 |
| D5 | `toolIndex` 留在调用方 | 存入协议对象 | 协议实现必须无状态，才能做单例 |
| D6 | 配置类错误不熔断 | 全部熔断 | 避免「配置问题伪装成容量问题」，排障成本远高于一次无效调用 |
| D7 | 强制关闭 Xinference 思考 | 透传由用户决定 | 桌面端不感知上游部署，正文空白是纯故障 |
| D8 | 先统计 `chars` 再归位 reasoning | 先归位再统计 | 让计费口径与字段搬移解耦 |
| D9 | `chatTest` 保留 `isXinference` 判断 | 复用 `prepareRequest` | 探活请求体形状不同源（`stream=false`、`max_tokens=64`），强行复用反而耦合 |

---

> 附：本次改造的验收锚点 —— `GatewayService` 中不再出现 `isAnthropic`；新增协议只需在 `upstream/` 下加一个类并在 `UpstreamProtocols` 注册一行；`af_usage_log` 中 Xinference 渠道的 `output_tokens` 与归位前口径一致。
