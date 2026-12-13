# AgentForge Desktop 工作台模型拉取与请求选择流程设计

> 所属：AgentForge Desktop 核心后台管理系统
>
> 模块：`用户工作台改造设计`（跨 `agentforge-desktop-ui` / `agentforge-desktop-server` / `agentforge-desktop-manage`）
>
> 关联文档：[用户账号与模型额度分配.md](../../用户账号与模型额度分配.md)、[网关模块设计.md](../网关模块设计/网关模块设计.md)、[系统配置管控设计.md](../系统配置参数/系统配置管控设计.md)
>
> 基准：桌面端 `agentforge-desktop-server`（Spring Boot 2.7 + MyBatis + SQLite）+ 桌面端 `agentforge-desktop-ui`（Vue 2.7 + Element UI）+ 后台 `agentforge-desktop-manage`（控制面 + 网关）
>
> 更新日期：2026-12-13

---

## 1. 背景与范围

桌面端的模型来源分为两类，互不覆盖：

| 维度 | `LOCAL` 自定义模型 | `PLATFORM` 内置模型 |
| --- | --- | --- |
| 配置者 | 用户 | 后台管理员 |
| 存放 | 本地 `conf/models.json` | 后台 `af_group / af_channel / af_channel_model / af_model` |
| 密钥 | 用户自己的 key | 后台密文，客户端不可见 |
| 调用 | 桌面直连上游 | 桌面 → 统一网关 → 上游 |
| 额度 | 不占平台积分 | 扣账号积分 |

本文聚焦「用户工作台」这一侧与后台管理系统的联动，说明三件事：

1. **拉取**：桌面端登录后如何从后台拉取「模型投影」，并与本地模型合并展示；
2. **标识**：内置模型为什么使用**负数 ID**，以及该 ID 如何稳定映射到平台模型；
3. **请求**：用户发起一次对话时，前端 → 桌面服务 → 网关 → 上游的**模型选择与匹配**全流程。

> 结论先行：**负数 ID 只存在于桌面本地（前端选择、会话 `model_id` 持久化、运行时缓存 key）；真正请求发起时，负数 ID 会被还原为平台模型 `code`，网关再按 `code` 匹配后台配置的内置模型**。

---

## 2. 总体链路

```
┌──────────────────────── 用户工作台（桌面） ────────────────────────┐
│ UI 选模型(负数ID) ─► submit modelId ─► desktop-server               │
│   ① /api/model-config/workbench-options  ← 合并 LOCAL + PLATFORM     │
│   ② /api/chat/tasks/submit body.modelId(负数)                       │
│   ③ configStore.effectiveModelId / findModel(负数)                  │
│   ④ LlmFactory(url=网关, key=用户API Key, modelName=平台code)       │
└───────────────────────────────┬────────────────────────────────────┘
                                │ OpenAI 兼容 POST /v1/chat/completions
                                ▼
┌──────────────────────── 统一后台（控制面 + 网关） ─────────────────┐
│ 网关 Authorization: Bearer <用户API Key> → userId                   │
│ code → af_model(ACTIVE) → group(ACTIVE) → 渠道映射 → 轮询/优先级选道 │
│ → upstream_model_name 改写 model → 注入解密渠道 key → 转发上游        │
│ → usage 归一化 → 积分预扣/结算 → 写 usage_log / credit_record        │
└─────────────────────────────────────────────────────────────────────┘
```

---

## 3. 本地工作台拉取模型与后台的关联

### 3.1 平台接入开关与后台地址（现状实现）

平台接入开关与后台根地址**由桌面服务端配置决定**，前端只感知开关，不直接持有后台地址：

```yaml
# agentforge-desktop-server/src/main/resources/application.yml
agentforge:
  desktop:
    account:
      platform-enabled: ${AGENTFORGE_DESKTOP_ACCOUNT_PLATFORM_ENABLED:true}
      platform-base-url: ${AGENTFORGE_DESKTOP_ACCOUNT_BASE_URL:http://127.0.0.1:17543}
```

- 前端启动时调用 `GET /api/account/config`，读取 `enabled`，决定是否渲染登录闸门（`src/config/platform.js`、`src/App.vue`）。
- `platformEnabled=true` 时工作台要求登录；`false` 时不展示登录入口，仅可使用本地模型，且不发起任何后台/网关调用。
- 登录请求 `POST /api/account/login` 只携带账号密码（`AccountLoginReq`），**后台根地址由服务端 `platform-base-url` 解析**，不向前端暴露。

> 与早期设计文档的差异：`manageSystemConf.baseUrl` 属于构建期前端配置，现状实现已收敛为桌面服务端的 `agentforge.desktop.account.*`；前端只通过 `/api/account/config` 获取开关。后台根地址统一由服务端派生，避免客户端被任意地址注入。

### 3.2 登录会话与两种凭据

登录成功后，桌面服务建立本地会话（`AccountSession`），加密落盘到 `~/.agentforge-desktop/account/session.enc`（AES-GCM + `local.key`，权限收紧为当前用户）：

| 会话字段 | 来源 | 用途 |
| --- | --- | --- |
| `baseUrl` | 服务端 `platform-base-url` | 派生网关 `+/v1`、开放 API `+/open/v1` |
| `token` | `/open/v1/auth/login` 返回的 JWT | 拉取模型投影、积分、Key 元信息 |
| `expiresAt` | JWT 过期时间（默认 1 天） | 会话有效性判断，过期要求重新登录 |
| `user` | 登录返回用户信息 | 展示账号、判断 Key 沿用 |
| `apiKey` | 用户 API Key（`sk-...`） | **调用网关的鉴权凭据** |

关键点：**JWT 用于控制面开放接口，用户 API Key 用于数据面网关调用**，两者分离。JWT 过期时保留用户 Key，同账号同后台重新登录可沿用。

### 3.3 模型投影接口

后台提供脱敏「模型投影」接口，返回给桌面端：

```
GET /open/v1/desktop/models          # JWT 鉴权
→ { "models": [
      { "modelId": 12, "code": "gpt-4o", "displayName": "GPT-4o",
        "supportsImage": true, "supportsTool": true,
        "free": false, "priceLabel": "0.29x", "tags": ["推荐"] }
   ] }
```

实现入口：

- `ModelController#projections()`（`.../modules/model/controller/ModelController.java:51`）
- `ModelServiceImpl#projections()`（`.../modules/model/service/impl/ModelServiceImpl.java:219`）

**投影过滤规则**（`ModelDao.xml` 的 `selectAvailable`）：

```
模型 ACTIVE
  且 所属分组 ACTIVE、未删除
  且 分组内至少存在一个「ACTIVE 渠道 + 该 code 的 enabled 渠道模型映射」
否则该模型**不下发**，前端也不展示。
```

投影**不返回** `baseUrl`、渠道 `apiKey`、`upstreamModelName`、分组/渠道信息，只返回模型身份、能力、价格标签与标签。

### 3.4 desktop-server 转换与缓存

`AccountServiceImpl#models()`（`.../modules/account/service/impl/AccountServiceImpl.java:205`）把投影转换为桌面内部 `ModelConfig`：

- `source = PLATFORM`
- `modelName = code`（后续作为网关请求的 `model`）
- `provider = OPENAI`（桌面统一用 OpenAI 兼容协议调网关，渠道协议由网关处理）
- `url = baseUrl + "/v1"`（网关地址）
- `apiKey = ""`（列表不落 Key，实际调用时由 `effectiveApiKey()` 从会话读取）
- `id = modelId(code)`（**负数稳定 ID**，见第 4 节）
- `name = displayName`、`supportsImage` 等来自投影

缓存与失效：

- 投影结果缓存 **30s**（`MODEL_CACHE_MILLIS = 30_000`），避免频繁拉取；
- 登录/登出/重置 Key/会话失效时 `revision++`，`DesktopConfigStore.revision()` 合并该值，运行时据此清理 Agent 缓存（`runtimeService.clearAll()` / `evict`）。

### 3.5 本地模型合并与前端展示

`DesktopConfigStore#listModels(includePlatform)`（`.../store/DesktopConfigStore.java:144`）：

- `includePlatform=false`：只返回本地 `models.json`（`GET /api/model-config/list`）；
- `includePlatform=true`：本地 + `accountService.models()`（`GET /api/model-config/workbench-options`）。

对应前端接口（`src/api/model.js`）：

```js
fetchModels()           // /api/model-config/list            只读本地
fetchWorkbenchModels()  // /api/model-config/workbench-options 本地 + 内置
```

展示与可选范围：

- `ModelSelect.vue` / 工作台下拉按 `source==='PLATFORM'` 分为「内置模型」「自定义模型」两组，内置模型展示 `priceLabel` 标签。
- Agent 绑定规则（`selectableModelIds`）：若 Agent 配置了 `model_ids`，除绑定模型外，**所有 PLATFORM 模型始终追加为可选**（内置模型按账号共享，不随 Agent 绑定裁剪）；未绑定任何模型时全部可选。
- 前端 `src/utils/modelSelection.js` 的 `selectableModels` 与后端逻辑保持一致：`PLATFORM || modelIds.includes(id)`。

---

## 4. 内置模型负数 ID 设计

### 4.1 为什么要负数

本地自定义模型使用 `models.json` 中**正数自增 ID**（`nextModelId()` 取当前最大 + 1）。内置模型不落本地文件，但前端选择、会话 `model_id` 持久化、运行时缓存 key 都需要一个稳定的模型标识，因此：

- 用**负数**保证与本地自增正数 ID **天然隔离**，避免撞号；
- 用**编码哈希**保证同一 `code` 在不同会话/重启后得到**相同 ID**，使会话和历史消息中持久化的 `model_id` 能重新映射回模型。

### 4.2 ID 生成算法

`AccountServiceImpl#modelId(String code)`（`.../AccountServiceImpl.java:220`）：

```java
// 取 code 的 SHA-256 前 6 字节（48 bit），映射为 -(value + 1)
byte[] b = SHA-256(code);
long value = 0;
for (int i = 0; i < 6; i++) value = (value << 8) | (b[i] & 255);
return -(value + 1);
```

取值区间为 `[-(2^48), -1]`：

- 负数：与本地正数 ID 隔离；
- 48 bit：落在 JS `Number.MAX_SAFE_INTEGER`（2^53）安全整数范围内，前端 `v-model` 与 `localStorage` 不会丢精度；
- 稳定：`code` 不变则 ID 不变，会话记录可长期复用；
- `projectModels` 内用 `Set<Long>` 检测冲突，冲突直接抛「内置模型 ID 冲突」。

### 4.3 负数 ID 的生命周期

| 阶段 | 形态 |
| --- | --- |
| 拉取投影 | `code` → `modelId(code)` 负数 |
| 前端选择 | `selectedModelId` 为负数，写入 `localStorage` |
| 提交对话 | `body.modelId` 为负数 |
| 会话持久化 | `ai_agent_session.model_id` / `ai_agent_session_message.model_id` 存负数 |
| 运行时缓存 | `AgentRuntimeService` 缓存 key 含负数 `model.id` |
| 请求网关 | 还原为 `modelName=code`，负数到此为止 |

### 4.4 约束：内置模型只读

`DesktopConfigStore` 对负数 ID 做保护：

- `upsertModel`：`id < 0` 直接抛「内置模型不可修改」；
- `deleteModel`：`id < 0` 直接抛「内置模型不可删除」；
- `validate`：只校验 `id >= 0` 的本地模型存在性；负数 ID 由投影动态校验；
- 前端 `ModelsPage.vue` 只展示 `GET /api/model-config/list`（本地模型），内置模型不进入编辑页。

即：**内置模型的增删改只发生在后台管理端，桌面端只读**。

### 4.5 负数 ID 的解析（关键）

`DesktopConfigStore#findModel(Long id)`（`.../DesktopConfigStore.java:167`）：

```java
if (id < 0 && accountService != null) {
    for (ModelConfig model : accountService.models()) { // 30s 缓存的当前投影
        if (id.equals(model.id)) return model;
    }
    return null;
}
// id >= 0：查本地 models.json
```

因此：**负数 ID 不是后台数据库主键，而是「平台模型 code 的本地投影 ID」**。真正请求时，`findModel(负数)` 命中的 `ModelConfig.modelName` 就是平台 `code`。

> 注意：负数 ID 依赖「当前登录会话的投影」解析。若模型在后台被下架、或用户退出登录，`accountService.models()` 不再包含该 code，`findModel(负数)` 返回 `null`，请求会以「模型不存在或已被删除」被拒绝——这是预期的可用性收敛。

---

## 5. 发起模型请求时的选择与匹配流程

### 5.1 前端选择并提交模型 ID

工作台 `ChatWorkbench.vue`：

- `availableModels`：`:modelIds` 绑定 + 所有 PLATFORM 模型；
- `refreshModelSelection()`：优先「当前会话记录的模型 → localStorage → Agent 默认模型 → 第一个可选模型」；
- 发送时 `submitChatTask({ aid, sessionId, message, modelId: selectedModelId, ... })`，`modelId` 为负数。

### 5.2 desktop-server 解析模型

`ChatTaskServiceImpl#submit` / `ChatController#stream`（两条入口一致）：

```java
Long modelId = configStore.effectiveModelId(agent, body.getModelId()); // 负数
ModelConfig model = configStore.findModel(modelId);                    // 负数→PLATFORM ModelConfig
```

`effectiveModelId(agent, requested)`（`.../DesktopConfigStore.java:216`）：

1. 取 `requested`；为空则 Agent `defaultModelId`；再为空则可选列表第一个；
2. 校验 `requested` 在 `selectableModelIds(agent)` 内，否则抛「模型不在当前 Agent 的可选范围内」；
3. 校验 `findModel(modelId) != null`（负数走投影解析）。

随后 `AgentSessionService.initChat(...)` 把 `model_id` 写入会话与 AI 消息，保证历史可追溯、可回放。

### 5.3 构建运行时 ChatModel（负数还原为 code）

`AgentRuntimeService#build(...)`（`.../modules/agent/runtime/AgentRuntimeService.java:229`）：

```java
LlmBasicConfig.builder()
    .provider(model.provider)                 // OPENAI
    .url(model.url)                           // baseUrl + "/v1"（网关）
    .modelName(model.modelName)               // = 平台 code（负数已还原）
    .apiKey(configStore.effectiveApiKey(model)) // PLATFORM → 用户 API Key
    .build();
```

`effectiveApiKey(model)`（`.../DesktopConfigStore.java:382`）：

- `PLATFORM` → `accountService.apiKey()`（当前会话的用户 API Key，**不是渠道 Key**）；
- `LOCAL` → 模型自身 `apiKey` → 环境变量 → 系统属性。

会话标题生成（`SessionTitleGenerationService`）也复用同一套 `findModel` + `effectiveApiKey` + `LlmFactory`，因此内置模型的标题生成同样走网关。

### 5.4 网关按 `code` 匹配平台内置模型（真正请求时）

桌面服务以 OpenAI 兼容协议发起：

```
POST {baseUrl}/v1/chat/completions
Authorization: Bearer <用户 API Key>
{ "model": "<平台 code>", "messages": [...], "stream": true }
```

网关 `GatewayService#chat`（`.../gateway/service/GatewayService.java:92`）：

1. **鉴权**：`PlatformSecurity` 解析 Bearer Key → SHA-256 比对 `af_api_key` → `userId`，校验账号/Key `ACTIVE`；
2. **找模型**：`modelService.findActive(code)` → `af_model` 按 `mode_code=code`（库中列名 `mode_code`，实体字段 `code`）查 `ACTIVE` 模型，并校验所属 `af_group` `ACTIVE`；不存在/下架 → `403 MODEL_OFFLINE`；
3. **找候选渠道**：`modelService.routes(model)` 命中
   `af_channel JOIN af_channel_model ON channel_id AND model_code=? AND enabled=1
    WHERE group_id=? AND channel.is_deleted=0 AND channel.status='ACTIVE'`；
   无路由 → `503 NO_AVAILABLE_CHANNEL`；
4. **选道**：`group.strategy=1` 取最高优先级（`priority` 升序首条），否则内存游标轮询；
5. **改写模型名**：`upstream.model = channel.upstreamModelName`，并删除请求体 `group_id`；
6. **注入渠道 Key**：`modelService.decryptChannelKey(channel.apiKeyCipher)` 解密后写入上游鉴权头（**只在网关内存中出现**）；
7. **转发上游**：按渠道协议（`OPENAI` / `ANTHROPIC`）透传或转换，流式/非流式均支持；
8. **计量结算**：按上游 usage 归一化 token（含缓存），积分预扣/多退少补，写 `af_usage_log` + `af_credit_record`（`request_id` 幂等）；
9. **响应**：对客户端把 `model` 还原为请求侧 `code`。

> 所以：**桌面端只知道 `code`，不知道也不会拿到渠道 `base_url` / `api_key` / `upstream_model_name`。内置模型的真实落点（分组、渠道、上游模型名）完全由后台在网关侧决定。**

### 5.5 端到端时序（以一次内置模型对话为例）

```
UI                   desktop-server                        后台/网关                   上游
│ 选负数 modelId         │                                    │                          │
│ submit(modelId) ─────► │                                    │                          │
│                        │ effectiveModelId / findModel(负数)    │                          │
│                        │ → ModelConfig{code, url=gateway, key}│                          │
│                        │ initChat 存 model_id(负数)            │                          │
│                        │ POST /v1/chat/completions ────────► │                          │
│                        │  (Bearer 用户Key, model=code)         │ 鉴权→code→model→group     │
│                        │                                    │ →渠道映射→选道              │
│                        │                                    │ →upstream_model_name ───► │
│                        │                                    │ ◄──────── usage ───────── │
│                        │                                    │ 预扣/结算/写日志            │
│                        │ ◄──────── SSE/JSON ─────────────── │                          │
│ ◄──── 流式渲染 ──────── │                                    │                          │
```

---

## 6. 密钥与地址边界（务必遵守）

| 字段 | 桌面端可见值 | 来源 | 说明 |
| --- | --- | --- | --- |
| 网关地址 | `platform-base-url + /v1` | 服务端配置 | 内置模型统一经此调用 |
| `apiKey` | **用户 API Key** | 登录会话 | 不是渠道 Key |
| `model` | **平台 `code`** | 模型投影 | 网关据此路由 |
| 渠道 `base_url` | 不可见 | 后台密文 | 仅网关内部转发 |
| 渠道 `api_key` | 不可见 | `af_channel.api_key_cipher` | 仅网关调用时解密 |
| `upstream_model_name` | 不可见 | `af_channel_model` | 仅网关改写 model 时使用 |

投影接口只下发 `modelId / code / displayName / 能力 / free / priceLabel / tags`，任何上游地址与密钥**永不下发客户端**。

---

## 7. 关键代码入口

### 7.1 桌面前端（`agentforge-desktop-ui`）

| 能力 | 位置 |
| --- | --- |
| 拉取模型列表/工作台模型 | `src/api/model.js`（`fetchModels` / `fetchWorkbenchModels`） |
| 账号登录/积分/Key | `src/api/account/index.js` |
| 平台开关 | `src/config/platform.js`、`src/App.vue` |
| 工作台模型分组/选择 | `src/pages/workbench/ChatWorkbench.vue`（`modelGroups` / `refreshModelSelection` / `submitChatTask`） |
| 可选模型规则 | `src/utils/modelSelection.js` |
| 内置模型只读表格 | `src/pages/models/ModelsPage.vue`（只读本地列表） |

### 7.2 桌面服务（`agentforge-desktop-server`）

| 能力 | 位置 |
| --- | --- |
| 账号会话/投影转换/负数 ID | `modules/account/service/impl/AccountServiceImpl.java`（`models()`、`modelId()`、`projectModels()`） |
| 模型合并/负数解析/Key 选择 | `store/DesktopConfigStore.java`（`listModels`、`findModel`、`effectiveModelId`、`effectiveApiKey`） |
| 模型配置接口 | `modules/model/controller/ModelConfigController.java` |
| 提交对话解析模型 | `modules/chat/service/ChatTaskServiceImpl.java`、`modules/chat/controller/ChatController.java` |
| 运行时构建 ChatModel | `modules/agent/runtime/AgentRuntimeService.java` |
| 会话 model_id 落库 | `modules/session/service/AgentSessionService.java` |

### 7.3 后台（`agentforge-desktop-manage`）

| 能力 | 位置 |
| --- | --- |
| 模型投影接口 | `modules/model/controller/ModelController.java:51` |
| 投影过滤/装配 | `modules/model/service/impl/ModelServiceImpl.java`（`projections` / `selectAvailable`） |
| 网关对话主流程 | `modules/gateway/service/GatewayService.java:92` |
| 模型→分组→渠道 | `modules/gateway/service/impl/GatewayModelServiceImpl.java`、`modules/gateway/store/GatewayModelStoreImpl.java` |
| 路由 SQL | `channel/mapper/ChannelDao.xml#selectRoutes` |
| 可用模型 SQL | `model/mapper/ModelDao.xml#selectAvailable` |

---

## 8. 边界与异常

| 场景 | 表现 |
| --- | --- |
| 未登录 | `accountService.models()` 返回空，工作台只有本地模型 |
| 模型后台下架/分组停用/渠道全停 | 投影不再下发；已存在的负数 `model_id` 解析为 `null`，请求提示「模型不存在或已被删除」 |
| 用户 Key 缺失 | `effectiveApiKey` 抛「请在账号设置中填写或重置用户 API Key」 |
| 负数 ID 冲突 | `projectModels` 抛「内置模型 ID 冲突」（极小概率，48 bit 哈希） |
| 修改/删除内置模型 | 桌面端直接拒绝（`upsertModel` / `deleteModel` 的 `id < 0` 保护） |
| 积分不足 | 网关预扣失败返回 `409 QUOTA_EXHAUSTED`，不请求上游 |
| 上游异常 | 网关退款并返回脱敏错误，`af_usage_log` 不落成功明细 |

---

## 9. 设计要点回顾

1. **拉取与展示**：后台投影只下发可用、脱敏模型；桌面端合并本地与内置，前端按 `source` 分组。
2. **负数 ID 是本地投影标记**：`code` 的 SHA-256 前 48 位取负，稳定、避冲突、安全整数；它不是后台主键。
3. **请求时才真正匹配内置模型**：负数 ID → `findModel` → `modelName=code` → 网关按 `code` 匹配 `af_model/af_group/af_channel_model` → 改写 `upstream_model_name` → 注入渠道 Key 转发。
4. **密钥不出后台**：桌面端只持有用户 API Key 与网关地址，渠道地址与密钥永不下发。
5. **可审计可回放**：会话与消息持久化 `model_id`，配合网关 `request_id` 可对账。
