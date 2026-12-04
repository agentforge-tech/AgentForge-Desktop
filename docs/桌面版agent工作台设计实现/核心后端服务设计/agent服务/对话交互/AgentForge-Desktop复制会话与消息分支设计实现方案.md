# AgentForge-Desktop 复制会话与消息分支设计实现方案

> 日期：2026-12-01  
> 适用版本：AgentForge-Desktop；AgentForge Framework 1.0.3-SNAPSHOT  
> 目标：支持用户从某条历史消息创建一个新的分支会话，新会话保留所选消息及之前的对话上下文，并可以在新会话中继续验证另一种问题情况。

> **2026-12-04 实施约束更新**：分支边界仅支持已结束的 AI 回复消息。以该消息的 `execution_id` 精确读取执行记忆快照，将 `content` 原样写入新会话记忆；缺少快照时整个 fork 事务失败。

## 一、需求理解与方案结论

### 1.1 业务场景

当一个会话已经积累了较长的分析过程，用户可能希望从某个历史节点开始验证另一种方案。例如：

1. 原会话已经完成了一条问题的分析。
2. 用户在某条已结束的助手回复处点击“分支到新聊天”。
3. 系统使用原会话的 `sessionId` 和选中的 `messageId` 创建一个新的会话。
4. 新会话复制选中消息以及它之前的所有消息，但不复制选中消息之后的内容。
5. 新会话拥有新的会话 ID 和新的消息 ID，原会话保持不变。
6. 用户进入新会话后继续输入，Agent 能够基于复制的历史上下文继续工作。

这与 ChatGPT 的“从此处开始一个新聊天”类似，本质是一个以历史消息为边界的会话分叉（fork），不是简单的会话重命名或页面复制。

### 1.2 方案结论

首版采用“服务端事务复制 + 新会话记忆初始化 + 前端跳转新会话”的方案：

1. 新增 `POST /api/agent/sessions/fork` 接口。
2. 请求传入源会话和 AI 边界消息，服务端校验消息归属、删除状态、角色和可复制状态。
3. 生成新的 UUID `session_id`，复制源会话的 Agent、模型、工作空间和上下文配置。
4. 用一条 `INSERT ... SELECT` 按 `seq_num <= 选中消息.seq_num` 复制会话消息，所有复制记录生成新的数据库主键。
5. `execution_id` 清空，复制消息视为历史快照，不复用旧任务执行实例。
6. 不复制 `ai_agent_session_message_event` 流事件表；历史回放依赖消息表中的 `events` 快照，新的执行不会复用旧消息事件流。
7. 按所选 AI 消息的 `execution_id` 查 `ai_agent_execution_memory`，将该行 `content` 原样写入目标会话的 `ai_agent_memory`，保证分支后的第一条新消息可以继续使用历史上下文。
8. 前端在发起请求前弹出二次确认；用户确认后调用接口，成功后刷新左侧会话列表、在列表中选中并高亮新会话，然后打开新会话并直接定位到消息末尾（最后一条消息位置）。

首版不引入新的会话表字段，不改变 AgentForge Framework 的接口，也不把复制逻辑放入 Agent Proxy。复制会话是一次性本地数据操作，属于 Desktop Session Service 和 Model/Agent Runtime 的组合能力。

## 二、前置改造：Agent 记忆跟随执行 ID

> 本章是复制会话能力的前置基础。执行记忆快照按 `execution_id` 保存历史上下文；
> 没有对应快照时，不能从该 AI 回复创建分支。

### 2.1 现状问题

当前记忆的唯一键是会话 UUID，与执行实例无关：

| 环节 | 代码位置 | 实际取值 |
| --- | --- | --- |
| 提交任务时指定记忆 | `ChatTaskServiceImpl.java:315` | `memoryId = init.getSessionId()` |
| 生成执行 ID | `ChatTaskServiceImpl.java:169` | `executionId = createExecutionId(runtime)` |
| 执行 ID 落库 | `SessionLifecycleMiddleware.java:86` | 仅写入 `ai_agent_session_message.execution_id` |
| 记忆实例缓存 | `MessageWindowChatMemoryProvider.get(memoryId)` | 一个 memoryId 一个 `ChatMemory` |
| 存储行 | `ai_agent_memory` | 一行一个 `memory_id = 会话 UUID` |

由此产生四个具体缺陷：

1. **历史执行记忆不可追溯**：同一会话执行 N 次，`ai_agent_memory` 始终是同一行被覆盖，跑完第 5 轮后第 3 轮的上下文已丢失。
2. **分支记忆边界靠推断**：记忆里没有消息锚点，只能假设「数据库第 N 条 USER ≈ 记忆里第 N 个 USER」。一旦窗口裁剪或某次执行中途失败，轮次错位就会静默生成错误上下文。
3. **记忆无法从消息表重建**：消息表有 `execution_id` / `content` / `events`，记忆里是含 thinking、tool_requests、tool_result 的 `ChatMessage`，两者无映射关系。
4. **全量覆盖写**：`MessageWindowChatMemory.add()` 是「读全量 → 追加 → 裁剪 → 覆盖写回」，多个记忆实例操作同一行时存在丢更新窗口。

### 2.2 改造选型

评估过两条路径：

| 方案 | 框架改动 | 执行间读写隔离 | 历史可追溯 | 实现成本 |
| --- | --- | --- | --- | --- |
| A. 框架新增 SPI，允许替换 memoryId | 需改 `ReActAgent` | 天然隔离 | 支持 | 中 |
| B. 桌面端 middleware 旁路落库 + 独立执行记忆表 | **零改动** | 靠回灌模拟 | 支持 | 低 |

**首版采用方案 B**，理由基于两条确定的产品约束：

- 当前**无多窗口**，不存在两个进程同时写同一份记忆；
- 分支**默认在运行结束后才允许**，克隆到的源执行记忆必然是稳定终态。

这两条约束消除了方案 A 的主要价值（执行间读写隔离、彻底消除并发覆盖），而方案 B 能以零框架改动的代价拿到「历史可追溯」和「分支精确克隆」两个核心收益。

方案 A 作为后续增强保留：若将来出现多窗口、或连续快速提交导致回灌窗口串扰，再引入 SPI 做彻底隔离。

### 2.3 新增执行记忆表

```sql
CREATE TABLE IF NOT EXISTS ai_agent_execution_memory (
    id               INTEGER PRIMARY KEY AUTOINCREMENT,
    memory_id        TEXT    NOT NULL,           -- 会话 UUID（ai_agent_session.session_id）
    execution_id     TEXT    NOT NULL,           -- 本次执行 ID
    ai_message_id    INTEGER          DEFAULT NULL, -- 对应 ai_agent_session_message.id
    boundary_seq_num INTEGER          DEFAULT NULL, -- 快照时的本轮 AI 消息 seq_num，便于排查
    state            TEXT    NOT NULL,           -- COMPLETED / FAILED / INTERRUPTED
    message_count    INTEGER NOT NULL DEFAULT 0,
    content          TEXT    NOT NULL,           -- ChatMessageCodec 编码结果
    create_time      TEXT    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_exec_memory
    ON ai_agent_execution_memory(memory_id, execution_id);
```

字段设计要点：

- `content` 与 `ai_agent_memory.content` **完全同构**（都是 `ChatMessageCodec.encodeAll` 的结果），克隆时可直接复制字符串，无需任何转换。
- `(memory_id, execution_id)` 唯一，写入走 UPSERT，重试或中断恢复不会产生重复行。
- `boundary_seq_num` 保留执行时的消息序号，便于排查；fork 直接使用 AI 消息的 `execution_id` 定位快照。
- 保留 `memory_id` 作为第一列索引，既能按会话查全部执行，也能按执行精确定位。

### 2.4 middleware 旁路落库

**为什么用 middleware 而不是改框架**

`AgentChatContext` 同时持有 `executionId`、`request.getMemoryId()`、`chatMemory` 三个字段，且 `onStop` / `onStopWithError` 回调能拿到完整 `chatContext`。因此 middleware 可以**读到**本次执行的最终记忆并落库，但**不能替换** `chatMemoryProvider` 的 key。

明确能力边界：

| 能力 | middleware 是否可行 |
| --- | --- |
| 执行收口时把本次记忆写入执行记忆表 | 可行 |
| 改变本次执行读写哪份记忆 | 不可行，需框架 SPI |

首版接受这一边界：记忆写入执行表，读取仍走 `ai_agent_memory` 最新行。

新增 `ExecutionMemorySnapshotMiddleware implements IAgentMiddleware`：

```java
// 正常收口
@Override
public void onStop(int currentStep, StopResult stopResult, AgentChatContext ctx) {
    persist(ctx, "COMPLETED");
}

// 异常收口
@Override
public void onStopWithError(int currentStep, Throwable error, AgentChatContext ctx) {
    persist(ctx, "FAILED");
}

// HITL 中断：必须落一份，否则恢复后的记忆没有执行归属
@Override
public void onInterruptRequested(int currentStep, SuspendInfo info, AgentChatContext ctx) {
    persist(ctx, "INTERRUPTED");
}
```

`persist` 的取值来源：

| 字段 | 取值方式 |
| --- | --- |
| `memory_id` | `ctx.getMemoryId()`（即会话 UUID） |
| `execution_id` | `ctx.getExecutionId()` |
| `content` | `ctx.getChatMemory().messages()` → `ChatMessageCodec.encodeAll` |
| `ai_message_id` | `ctx.getExtensions()` 中的 `SessionLifecycleMiddleware.EXT_AI_MESSAGE_ID` |
| `boundary_seq_num` | 从 `SessionLifecycleMiddleware.EXT_SEQ_NUM` 扩展字段取本轮 AI 消息序号 |

装配位置：`AgentRuntimeService.build()` 的 `.middleware(...)` 链，与 `streamingMiddleware`、`sessionLifecycleMiddleware` 同级。

写入必须走 UPSERT 且失败只记日志，不能因落库异常影响主流程收口：

```sql
INSERT INTO ai_agent_execution_memory(...)
VALUES(...)
ON CONFLICT(memory_id, execution_id) DO UPDATE SET
    state = excluded.state,
    message_count = excluded.message_count,
    content = excluded.content;
```

### 2.5 运行时读取路径保持不变

首版**不修改** `ChatTaskServiceImpl.start()` 里的 `memoryId(init.getSessionId())`，原因：

- 记忆读取仍是「会话最新态」，与现有行为完全一致，无回归风险；
- `ai_agent_memory` 继续由 `MessageWindowChatMemory` 正常维护，中间件只是旁路复制，不介入读写。

也就是说：`ai_agent_execution_memory` 是**追加的事实记录**，`ai_agent_memory` 是**可变的最新态**。二者在每次执行收口后内容一致，但前者保留全部历史。

### 2.6 回灌兜底（可选，首版不启用）

理论上存在一种情况：需要「以某次历史执行的记忆作为起点」继续对话（例如用户从历史节点恢复工作）。此时需要把执行表的一行回灌到 `ai_agent_memory`。

首版不启用该能力，因为分支功能已经通过「新会话 + 复制记忆」实现了等价效果，且不会污染源会话。若将来需要，回灌语义为：

```text
读 ai_agent_execution_memory(memory_id, execution_id)
  → 校验 state = COMPLETED
  → 覆盖写 ai_agent_memory(memory_id, content)
```

注意该操作会破坏「最新态」语义，必须配合执行状态校验与用户确认。

### 2.7 存储增长与清理

每个执行一份全量记忆，长会话会持续增长。清理策略：

- 按 `memory_id` 保留最近 N 条（建议 N = 20）执行的记录；
- 被分支引用的记录打 `pinned = 1` 标记，不参与清理；
- 清理在应用启动后或会话删除时异步执行，不阻塞主流程。

首版可先只保留「最近 N 条 + 被引用」的规则，`pinned` 字段作为后续增强。

## 三、当前实现与关键数据语义

### 3.1 会话 ID 的双重语义

当前桌面端同时存在两种 ID，实施时必须严格区分：

| 名称 | 类型 | 用途 |
| --- | --- | --- |
| `ai_agent_session.id` | `Long` | 会话数据库主键；`ai_agent_session_message.session_id` 外键语义实际指向它；现有 `/api/agent/sessions/detail` 等接口的 `sessionId` 字段当前也传它 |
| `ai_agent_session.session_id` | `String` | Agent 会话 UUID；提交聊天任务时传递；`SqliteChatMemoryStore` 使用它作为 `memory_id` |
| `ai_agent_session_message.id` | `Long` | 消息数据库主键；前端历史回放和流式任务都使用它作为 `messageId` |

为避免新接口混淆，服务端内部统一使用以下命名：

```text
sourceSessionPk  = ai_agent_session.id
sourceSessionKey = ai_agent_session.session_id
sourceMessageId  = ai_agent_session_message.id
targetSessionPk  = 新会话的 ai_agent_session.id
targetSessionKey = 新会话的 ai_agent_session.session_id
```

对外请求建议使用 `sourceSessionId` 和 `sourceMessageId`，其中 `sourceSessionId` 兼容当前前端调用语义，值为会话表主键。响应同时返回新会话的 `id` 和 `sessionId`，前端后续打开会话时使用现有接口约定。

### 3.2 当前消息持久化结构

`ai_agent_session_message` 当前已经包含复制所需的主要快照信息：

- `seq_num`：会话内消息顺序，作为分支边界。
- `role_type`：用户消息或 AI 消息。
- `status`：消息执行状态。
- `content`：消息文本快照。
- `events`：AI 流式事件 JSON 快照，用于历史回放。
- `req`：用户原始请求和资源快照，用于历史资源展示。
- `model_id`、耗时、开始时间、结束时间：历史展示信息。
- `execution_id`：旧任务执行实例标识，分支后不能复用。

前端 `sessionReplay.js` 使用消息记录的 `id` 作为助手消息的 `messageId`。`INSERT ... SELECT` 为复制消息生成新 ID；前端打开新会话时按现有接口重新读取消息，无需 fork 接口逐条返回新 ID。

### 3.3 Agent 记忆现状

桌面端使用：

```text
MessageWindowChatMemoryProvider
    -> SqliteChatMemoryStore
    -> ai_agent_memory(memory_id = session_id)
```

`ai_agent_memory.content` 保存 AgentForge `ChatMessage` 列表。AI 回复消息的 `execution_id` 可以关联该轮结束时的 `ai_agent_execution_memory.content`；两张记忆表使用相同编码，因此无需解析消息列表或推断轮次边界。

因此不能只复制会话消息表：如果新会话的 `ai_agent_memory` 为空，页面虽然能显示复制后的历史记录，但 Agent 无法在分支中继续使用历史上下文。执行记忆 `content` 的原样复制是 fork 事务的必需步骤。

## 四、总体流程

```mermaid
sequenceDiagram
    participant U as ChatWorkbench
    participant C as AgentSessionController
    participant S as AgentSessionService
    participant DB as SQLite
    participant M as SqliteChatMemoryStore
    participant R as AgentRuntimeService

    U->>U: 在已结束的 AI 回复点击“分支到新聊天”，弹出二次确认
    U->>C: 用户确认后 POST /api/agent/sessions/fork
    C->>S: forkSession(sourceSessionPk, sourceMessageId)
    S->>DB: 查询源会话与边界消息
    S->>DB: 校验 AI 消息归属、状态、删除标记
    S->>DB: 创建新的 session_id 和会话记录
    S->>DB: INSERT ... SELECT 复制 seq <= 边界的消息快照
    S->>DB: 按边界 execution_id 读取执行记忆 content
    S->>M: 将 content 原样写入 targetSessionKey
    S-->>C: 返回新会话详情和复制统计
    C-->>U: 返回新会话
    U->>U: 刷新会话列表，选中并高亮新会话
    U->>U: 打开新会话并滚动到消息末尾
    U->>R: 在 targetSessionKey 上提交下一条消息
    R->>M: 读取分支历史记忆
```

二次确认只发生在前端；用户取消时不会产生任何服务端请求。确认成功后，前端先刷新左侧列表并把新会话设为选中项，再加载新会话消息并定位到最后一条消息，保证用户看到的是分支的最新上下文位置。

服务端复制必须在一个事务中完成。会话、消息和记忆初始化任一步失败，都不能返回一个“半复制”的新会话。

## 五、接口设计

### 5.1 请求接口

```http
POST /api/agent/sessions/fork
Content-Type: application/json
```

请求体：

```json
{
  "sourceSessionId": 1024,
  "sourceMessageId": 2088
}
```

字段说明：

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `sourceSessionId` | `Long` | 是 | 源会话的数据库主键，即现有接口中的会话 `sessionId` |
| `sourceMessageId` | `Long` | 是 | 源会话中已结束的 AI 回复消息主键 |

内部 DTO 建议：

```text
modules/session/domain/SessionForkReq.java
    Long sourceSessionId;
    Long sourceMessageId;
```

不建议让前端传目标会话 ID、复制数量或结束序号。目标会话 ID 和复制范围必须由服务端根据源数据计算，避免客户端篡改复制边界。

### 5.2 响应结构

建议新增 `SessionForkVo`，不要让前端通过再次查询猜测本次复制了哪些内容：

```json
{
  "session": {
    "id": 1099,
    "sessionId": "b5a3c2a8-4a8c-4c4b-9a73-1baf3a63d9e0",
    "aid": "demo-agent",
    "title": "分析订单异常（分支）",
    "status": 0,
    "modelId": 3,
    "workspaceId": 12,
    "workspacePath": "/workspace/demo",
    "messageCount": 6
  },
  "sourceSessionId": 1024,
  "sourceMessageId": 2088,
  "copiedMessageCount": 6,
  "copiedToSeqNum": 6,
  "sourceExecutionId": "exec-7f3a1c",
  "degradedMemory": false
}
```

`session` 可以复用当前 `SessionVo` 结构；新增字段只用于前端提示、埋点和测试断言。

记忆来源相关字段：

| 字段 | 说明 |
| --- | --- |
| `sourceExecutionId` | 本次分支取用的源执行记忆所属 `execution_id`，成功时非空 |
| `degradedMemory` | 为兼容响应结构而保留；当前仅支持精确快照复制，成功时固定为 `false` |

缺少执行 ID 或执行记忆快照时接口失败，不返回降级记忆分支。

### 5.3 错误语义

首版沿用当前桌面端的参数异常风格，同时建议在全局异常处理层补充明确的业务错误码：

| 场景 | 建议状态 | 错误提示 |
| --- | --- | --- |
| 源会话不存在或已删除 | 404 | `源会话不存在或已被删除` |
| 消息不存在、已删除或不属于源会话 | 400/404 | `消息不属于源会话` |
| 边界不是 AI 回复消息 | 400 | `只能从 AI 回复消息创建分支` |
| 选中消息仍在生成或等待审批 | 409 | `当前消息尚未完成，暂不能创建分支` |
| 缺少执行 ID 或执行记忆快照 | 409 | `无法复制 Agent 记忆` |
| 源会话无可复制消息 | 400 | `源会话没有可复制内容` |
| 复制事务失败 | 500 | `创建分支会话失败，请重试` |

前端不应在调用失败时切换当前会话，当前页面和源会话保持不变。

## 六、复制边界和数据规则

### 6.1 复制范围

以选中消息的 `seq_num` 为边界：

```text
copyMessages = sourceMessages where seq_num <= selectedMessage.seq_num
```

示例：

| seq_num | 角色 | 是否复制 |
| ---: | --- | --- |
| 1 | USER | 是 |
| 2 | AI | 是 |
| 3 | USER | 是 |
| 4 | AI | 选中，复制 |
| 5 | USER | 否 |
| 6 | AI | 否 |
| 7 | USER | 否 |

分支只停在已结束的 AI 回复之后。新会话保留该轮完整问答与执行记忆，后续消息均不复制。

### 6.2 允许的消息状态

建议允许复制：

- AI 消息：`SUCCEEDED`、`FAILED`、`CANCELLED`、`TIMEOUT_CANCELLED`。

不允许 USER 消息作为边界。AI 消息出现以下状态时也拒绝：

- `CREATED`：只有占位记录，尚未开始执行。
- `RUNNING`：流式输出仍在变化。
- `CANCELLING`：停止请求尚未收口。
- `WAITING_HITL`：审批上下文属于旧执行实例，不能直接移植到新会话。

拒绝活动消息的原因不是页面限制，而是保证分支边界是稳定快照，避免复制出半截 `events`、悬挂的 `execution_id` 或不可恢复的 HITL 状态。

### 6.3 会话字段复制规则

| 字段 | 新会话取值 | 说明 |
| --- | --- | --- |
| `id` | 数据库重新生成 | 不能复制源主键 |
| `session_id` | 新 UUID | 作为新 Agent 记忆 ID |
| `aid` | 源会话值 | 保持同一个 Agent |
| `title` | 源标题 + `（分支）` | 不触发标题模型，避免额外调用；超过长度时按现有标题规则截断 |
| `status` | `IDLE` | 新分支没有活动任务 |
| `model_id` | 源会话值 | 保持当前模型选择 |
| `workspace_id` / `workspace_path` | 源会话值 | 分支继续使用同一工作空间 |
| `context` | 源会话快照 | 复制当前会话配置，后续更新互不影响 |
| `pin_order` | `0` | 默认不把每个分支都设为置顶 |
| `create_user_id` | 源会话值 | 保持桌面端当前用户语义 |
| `create_time` / `modify_time` | 当前时间 | 让新分支显示在最近会话中 |
| `is_deleted` | `0` | 新会话有效 |

标题建议使用：

```text
原标题（分支）
```

如果源标题已经是分支标题，可以继续使用 `原标题（分支 2）` 的形式；首版不强制维护分支树编号，避免增加数据库字段。

### 6.4 消息字段复制规则

用一条 `INSERT ... SELECT` 复制符合边界的消息，由数据库为每行生成新主键，不修改源消息的 `session_id`：

| 字段 | 复制策略 |
| --- | --- |
| `id` | 重新生成 |
| `session_id` | 设置为目标会话数据库主键 `targetSessionPk` |
| `seq_num` | 保留源消息顺序；也可以按复制列表从 1 重新编号，首版建议保留原序号 |
| `role_type` / `status` | 保留历史展示语义 |
| `started_at` / `finished_at` / `elapsed_ms` | 保留，用于历史耗时展示 |
| `model_id` | 保留 |
| `content` / `events` / `req` | 保留快照，保证历史回放和资源展示一致 |
| `execution_id` | 必须置空 |
| `create_user_id` | 保留源值 |
| `is_deleted` | 设置为 `0` |
| `create_time` / `modify_time` | 建议保留原消息时间，保持对话时间线；新会话本身的时间使用当前时间 |

如果后续消息事件表被用于精确续流，则需要增加“复制消息事件并建立新 messageId 映射”的能力；首版分支只复制已完成历史，因此不复制 `ai_agent_session_message_event`。

## 七、服务端落地设计

### 7.1 包结构

建议继续沿用当前 Session 模块，不新建独立 Fork 模块：

```text
modules/session/
├── controller/
│   └── AgentSessionController.java          # 新增 /fork
├── dao/
│   ├── AgentSessionMapper.java              # 复用会话查询与插入
│   └── AgentSessionMessageMapper.java       # 单条 INSERT ... SELECT 复制消息
├── domain/
│   ├── SessionForkReq.java
│   ├── SessionForkVo.java
│   └── SessionForkResult.java               # 可选，内部结果
└── service/
    ├── AgentSessionService.java              # 编排事务
    └── SessionForkMemoryService.java        # 分支记忆初始化
```

记忆存储的通用能力继续放在：

```text
store/SqliteChatMemoryStore.java
```

不建议在 `ChatWorkbench.vue` 中拼接历史消息，也不建议让 Controller 直接操作两张表。

### 7.2 Service 主流程

```java
@Transactional(rollbackFor = Exception.class)
public SessionForkVo forkSession(Long sourceSessionPk, Long sourceMessageId) {
    AgentSessionPojo source = requireOwned(sourceSessionPk);
    AgentSessionMessagePojo boundary = requireForkableMessage(source, sourceMessageId);

    AgentSessionPojo target = buildForkedSession(source, now());
    sessionMapper.insertWithContext(target);

    int copiedCount = messageMapper.insertForkedUntil(
            source.getId(), target.getId(), boundary.getSeqNum());
    if (copiedCount <= 0) throw new IllegalArgumentException("源会话没有可复制内容");

    ForkMemoryResult memory = memoryService.initializeFromMemory(
            source.getSessionId(), target.getSessionId(), boundary.getExecutionId());
    return buildForkResult(source, boundary, target, copiedCount, memory);
}
```

实际实现中需要注意：

1. 先校验边界消息属于源会话，且是已结束的 AI 回复；其 `execution_id` 必须非空。
2. `INSERT ... SELECT` 只复制 `is_deleted = 0` 且 `seq_num <= 边界序号` 的消息。
3. 源会话可以在复制时继续产生后续消息，复制范围只由已经读取并校验的边界序号决定。
4. 新会话插入成功但消息或记忆写入失败时，事务必须回滚。
5. 复制完成后不修改源会话的标题、状态、消息和记忆。
6. Controller 只负责参数校验和调用 Service；复制条数来自 SQL 的受影响行数。

### 7.3 Mapper 设计

消息复制使用以下 Mapper 方法：

```java
@Insert("INSERT INTO ai_agent_session_message("
        + "session_id,seq_num,role_type,status,started_at,finished_at,elapsed_ms,model_id,"
        + "content,events,req,execution_id,create_user_id,is_deleted,create_time,modify_time)"
        + " SELECT #{targetSessionId},seq_num,role_type,status,started_at,finished_at,elapsed_ms,"
        + "model_id,content,events,req,NULL,create_user_id,0,create_time,modify_time"
        + " FROM ai_agent_session_message WHERE session_id=#{sourceSessionId}"
        + " AND seq_num <= #{maxSeqNum} AND is_deleted=0 ORDER BY seq_num ASC")
int insertForkedUntil(Long sourceSessionId, Long targetSessionId, Integer maxSeqNum);
```

SQL 不复制 `id`，由 SQLite 为每条目标消息生成新主键；`execution_id` 显式写 `NULL`。会话插入使用 `AgentSessionMapper.insertWithContext`，保留工作空间、上下文配置并写入新 `session_id`。

### 7.4 分支记忆的真实切换与拷贝

这是本功能能否真正“继续对话”的关键步骤。分支不是复制页面上的一段文本，而是**把源会话某一时刻 Agent 真实持有的 `ChatMessage` 上下文，切换到新会话的新 `memory_id` 上**。

#### 7.4.1 为什么必须做「切换」

Agent 后续推理读的是 `ai_agent_memory` 中 `memory_id = 新会话 UUID` 的记录。如果这一步没做或做错：

- 页面能看到复制的历史，但用户在分支里发第一条消息时，模型拿不到任何上下文；
- 或者拿到的是错误的上下文（轮次错位），表现为「答非所问」，且没有任何报错，属于最危险的静默错误。

因此记忆初始化与「建会话」「复制消息」必须在**同一个事务**内完成，任一步失败整体回滚。

#### 7.4.2 按 AI 消息的 executionId 直接复制

仅允许已结束的 AI 回复作为边界。该消息的 `execution_id` 指向本轮结束时保存的完整执行记忆，因此不需要解析 `ChatMessage`、按 USER 轮次推断或裁剪快照。

```sql
SELECT content, message_count
  FROM ai_agent_execution_memory
 WHERE memory_id = #{sourceSessionKey}
   AND execution_id = #{boundary.executionId}
 LIMIT 1;
```

`SessionForkMemoryService` 校验快照存在且 `message_count > 0`，然后调用 `SqliteChatMemoryStore.replaceEncodedMessagesStrict(targetSessionKey, content)`，将编码后的字符串原样写入目标 `ai_agent_memory`。读取或写入失败直接抛出，外层事务回滚会话、消息与记忆。

目标会话首次执行时，`ChatTaskServiceImpl` 使用新的 `targetSessionKey` 作为 `memoryId`，读到的就是分支边界对应执行的完整记忆。新会话首次执行完成后，中间件再以新的 `execution_id` 写入自己的执行记忆快照；当前实现不额外创建种子执行记忆行。

#### 7.4.3 新 memoryId 与内容复制

这两件事容易混淆，必须区分：

| 动作 | 含义 | 本方案做法 |
| --- | --- | --- |
| **切换 memoryId** | 让后续推理读写新的 `memory_id` | 依赖 `ai_agent_session.session_id` 本身就是新 UUID，天然切换 |
| **拷贝记忆内容** | 把边界执行的编码快照写入新 `memory_id` | `replaceEncodedMessagesStrict` 原样写入目标行 |
| **记录来源** | 标识本次 fork 的源执行 | 响应和日志中的 `sourceExecutionId`；当前没有持久化的分支来源字段 |

不做「切换」只做「拷贝」→ 上下文错位；不做「拷贝」只做「切换」→ 新会话失忆。

#### 7.4.4 执行记忆与消息的关联

AI 回复消息和执行记忆快照共享 `execution_id`，并分别由源会话数据库主键和源会话 UUID 限定归属。fork 使用 `(sourceSessionKey, boundary.executionId)` 查快照，不使用 `boundary_seq_num` 推断，不依赖记忆窗口中的 USER 消息数量。历史会话若没有对应快照，明确失败，不生成缺少上下文的分支。

#### 7.4.5 工具调用消息的处理

`ai_agent_session_message.events` 可完整回放工具卡片，但不是 `ChatMessage` 列表的直接映射。复制时两者职责分离：

- 页面历史展示：保留并复制 `events`，工具调用过程正常展示；
- Agent 继续执行：直接复制 `ChatMessage` 快照中的 AI、工具调用与工具结果上下文，不把旧工具结果重新当作活动任务执行；
- 复制消息表的 `events` JSON 只服务页面回放，不作为新任务的事件流；
- 不复制旧的 HITL 请求与 `execution_id`，HITL 活动消息也不能作为分支边界。

#### 7.4.6 失败处理

记忆初始化失败时整个 fork 事务必须失败，不返回「能展示历史但无法正确继续对话」的半成品分支。当前成功日志记录：

```text
sourceSessionPk、sourceMessageId、targetSessionPk、copiedMessageCount、sourceExecutionId、degradedMemory
```

不记录用户原始消息、资源绝对路径或完整 Agent Prompt。

`SqliteChatMemoryStore` 的默认方法会捕获异常后返回空结果，这种容错语义不适合 fork。分支使用 `replaceEncodedMessagesStrict()` 原样写入快照内容；查询、校验或写入失败直接抛出，让外层 `@Transactional` 回滚会话、消息与记忆写入。

## 八、前端交互设计

### 8.1 操作入口

在已结束的 AI 回复操作栏提供“分支到新聊天”入口：

- 用户消息不显示分支入口；后端也拒绝 USER 消息作为边界。
- 流式生成中的助手消息、等待审批消息、停止收口中的消息不展示或置灰。
- 源会话正在生成其他后续消息时，仍可以从更早的已完成消息分支。
- 当前消息没有后端 `messageId` 时不允许操作，避免对临时消息发起无效请求。

当前按钮文案为 `分支到新聊天`。

### 8.2 二次确认

分支会新增一条会话记录，属于用户可见的数据新增操作，点击按钮后必须经过二次确认，避免误触产生冗余分支会话。

确认交互要求：

- 标题：`分支到新聊天`。
- 正文：`将创建新会话并进入该会话，原会话保持不变。`
- 按钮：主按钮 `创建分支`，次按钮 `取消`。
- 点击 `取消` 或按 `Esc`：不发送任何请求，不改变当前会话、左侧列表和消息滚动位置，按钮立即退出 loading。

用户确认前不发起接口调用；确认后关闭弹窗、按钮进入 loading，直到接口返回，期间不允许再次弹出确认框。

### 8.3 前端调用链

```text
ChatWorkbench.vue
  -> forkFromMessage(message)
  -> 打开二次确认弹窗
  -> 用户点击“创建分支”
  -> api/session.js: forkSession(sourceSessionId, sourceMessageId)
  -> POST /api/agent/sessions/fork
  -> 刷新 sessionList / topList
  -> 在左侧列表选中新会话（active 高亮 + 滚动到可视区域）
  -> openSession(response.session)
  -> fetchSessionMessages(targetSessionId)
  -> replaySessionMessages(copiedMessages)
  -> 滚动到新会话最后一条消息位置（滚动到底部）
```

建议 `session.js` 增加：

```js
export function forkSession(sourceSessionId, sourceMessageId) {
  return post(SESSION_BASE + '/fork', {
    sourceSessionId,
    sourceMessageId
  })
}
```

点击后的页面行为：

1. 先弹出二次确认；用户取消则流程结束，不产生任何请求。
2. 用户确认后按钮进入 loading，防止连续点击产生多个重复分支。
3. 调用成功后刷新左侧会话列表（`sessionList` / `topList`）。
4. 刷新完成后在列表中把新会话设为当前选中项并高亮，如果它不在可视区域则滚动到可见位置。
5. 自动打开返回的新会话，并直接定位到该会话的最后一条消息（滚动到底部），用户看到的是分支边界处的上下文。
6. 不改变源会话内容；当前聊天流不需要停止，如果用户从旧消息分支，源会话仍可继续运行。
7. 调用失败只提示错误，不切换会话，不刷新列表选中态，保持源会话与当前滚动位置不变。

### 8.4 进入新会话与列表表现

- 新会话默认显示 `源标题（分支）`。
- 新分支作为新会话进入最近列表，按现有最近会话排序规则出现在靠前位置（不强制改变置顶分组）。
- 分支不默认置顶。
- 打开新会话后定位到最后一条复制消息（即分支边界消息），而不是停留在顶部或上次浏览位置。
- 消息加载存在异步（先拉取消息再回放 `events`）时，滚动定位必须放在消息渲染完成之后执行：可用 `nextTick` 结合消息列表渲染完成回调，或复用现有会话切换后的定位逻辑，避免在空列表上滚动到底部而失效。
- 打开新会话后输入框为空且获得焦点，用户可以立即输入新的验证问题。
- 左侧源会话仍保持原标题和原消息数量，仅失去选中高亮。

## 九、并发、一致性和安全边界

### 9.1 并发处理

复制是源会话的快照操作，不需要锁住整个源会话：

- 读取边界消息后固定 `boundarySeqNum`。
- 只复制 `seq_num <= boundarySeqNum` 的记录。
- 源会话后续新增消息不会进入本次分支。
- 源会话的活动任务不影响更早已完成消息的分支。

前端通过按钮 loading 降低重复点击；如果后续发现重复分支问题明显，可以增加请求 `requestId` 和本地幂等记录，但首版不建议为了幂等引入新表。

### 9.2 源数据校验

Service 必须按以下顺序校验：

1. `sourceSessionPk` 非空。
2. 源会话存在且未逻辑删除。
3. `sourceMessageId` 非空。
4. 消息存在且未逻辑删除。
5. 消息 `session_id == sourceSessionPk`。
6. 消息状态允许作为稳定历史边界。
7. `seq_num` 合法且能查询到至少一条复制记录。

即使桌面端当前是本地单用户，也要保留会话与消息归属校验，避免前端误传其他会话消息造成数据串接。

### 9.3 敏感信息处理

- `req` 和 `events` 是已有本地数据库快照，复制时不新增日志输出。
- 日志只记录 ID、数量、耗时和状态。
- 不打印用户原始文本、文件绝对路径、API Key、工具参数和事件全文。
- 新分支不复用旧 `execution_id`、HITL 批次或流式事件主键。

## 十、测试方案

### 10.1 Service 单元测试

至少覆盖：

1. 选中 AI 消息时，复制该消息及之前消息。
2. 选中 USER 消息时拒绝创建分支。
3. 目标会话生成新的 `id` 和 UUID `session_id`。
4. 复制消息 ID 全部重新生成，源消息 ID 不被复用。
5. 复制消息的 `execution_id` 为空。
6. 源消息不属于源会话时拒绝。
7. 源会话不存在、已删除时拒绝。
8. `CREATED`、`RUNNING`、`CANCELLING`、`WAITING_HITL` 边界消息拒绝。
9. 复制消息或记忆初始化失败时事务回滚。
10. 新会话继承 Agent、模型、工作空间和 context，但状态为 `IDLE`、置顶序号为 `0`。
11. 新会话 `ai_agent_memory.content` 与边界 AI 执行快照的 `content` 完全一致。
12. 源会话继续追加新消息时，本次分支不包含边界之后的内容。
13. 存在执行记忆快照时，按边界 AI 消息的 `execution_id` 定位，返回的 `sourceExecutionId` 非空、`degradedMemory=false`。
14. 无执行记忆快照时，fork 失败且事务回滚。
15. 执行记忆的 UPSERT 幂等：同一 `(memory_id, execution_id)` 重复收口不产生重复行。
16. HITL 中断时也会写入 `state=INTERRUPTED` 的执行记忆。

### 10.2 Mapper / SQLite 集成测试

使用临时 SQLite 数据库验证：

- 单条 `INSERT ... SELECT` 只复制 `seq_num <= 边界序号` 且未删除的消息。
- 复制后新会话消息数量与 `copiedMessageCount` 一致。
- `events`、`req`、资源快照未被截断。
- 新消息不出现在源会话中。
- `ai_agent_memory` 的 `memory_id` 使用目标 UUID，而不是目标数据库主键。
- 事务回滚后不存在孤立的目标会话。
- `ai_agent_execution_memory` 唯一索引生效，重复执行为 UPDATE 而非新增行。
- 分支后目标会话的 `ai_agent_memory.content` 与源执行快照 `content` 字符串一致。
- 缺少源快照时，不留下目标会话、消息或记忆记录。

### 10.3 前端验收用例

1. 三轮完整对话，用户消息不显示分支入口。
2. 从第一轮 AI 回复分支，验证第一轮完整问答可见。
3. 从中间消息分支，验证后续原消息不出现。
4. 新分支继续发送问题，Agent 能引用复制历史回答。
5. 原会话和新会话的消息 ID、会话 ID 均不同。
6. 正在输出、等待审批和停止收口时，分支按钮不可用。
7. 连续点击按钮时不会错误切换到多个新会话。
8. 复制包含本地文件资源的用户消息，历史资源展示正常，日志不泄露绝对路径。
9. 源会话有后台标题生成时，分支标题仍由分支规则控制，不被标题任务覆盖。
10. 点击“分支到新聊天”后弹出二次确认。
11. 二次确认中点击“取消”或按 `Esc`，不产生请求、不新增会话、当前会话与滚动位置保持不变。
12. 确认后左侧列表完成刷新，新会话处于选中高亮状态，并在列表可视区域内可见。
13. 进入新会话时直接定位到最后一条消息位置（底部），而非顶部或中途位置。
14. 连续快速点击确认按钮只产生一个分支会话。

## 十一、实施拆分与落地顺序

建议按以下顺序实现：

### 第零阶段：Agent 记忆跟随执行 ID（前置基础）

本章第二章的改造，建议先于分支功能落地，或者至少与分支功能同批上线。

1. 新增增量 SQL：`ai_agent_execution_memory` 表与 `(memory_id, execution_id)` 唯一索引。
2. 新增 `AgentExecutionMemoryPojo` 与 `AgentExecutionMemoryMapper`（UPSERT 写入、按 `(memory_id, execution_id)` 精确查询）。
3. 新增 `ExecutionMemorySnapshotMiddleware`，在 `onStop` / `onStopWithError` / `onInterruptRequested` 落库。
4. 在 `AgentRuntimeService.build()` 的 `.middleware(...)` 链中装配。
5. 验证：一次完整执行结束后，执行记忆表新增一行且 `content` 与 `ai_agent_memory` 一致。
6. 验证：同一 `execution_id` 重复收口不产生重复行。

该阶段不改 `ChatTaskServiceImpl` 的 `memoryId` 取值，运行时不感知变化，风险可控。

### 第一阶段：后端会话、消息和执行记忆复制

1. 新增 `SessionForkReq`、`SessionForkVo`（含 `sourceExecutionId`、`degradedMemory`）。
2. 新增 `AgentSessionController.fork()`。
3. 扩展 `AgentSessionMessageMapper`，用单条 `INSERT ... SELECT` 复制边界内消息。
4. 在 `AgentSessionService` 实现事务复制。
5. 完成源会话、边界消息、状态和归属校验。
6. 新增 `SessionForkMemoryService`，按边界 AI 消息的 `execution_id` 查询执行快照并原样复制 `content`。
7. 使用目标 UUID 写入新的 `ai_agent_memory.memory_id`。
8. 补充工具调用、图片/资源请求和缺少执行快照时的回滚测试。
9. 验证分支后的第一条消息可以使用历史上下文。

会话记录、历史消息和 Agent 记忆必须在同一事务语义下完成；不能先返回一个只有页面历史而没有 Agent 记忆的分支。

`SessionForkMemoryService` 只使用 `(sourceSessionKey, boundary.executionId)` 精确定位源快照，校验非空后将 `content` 原样写入目标 `ai_agent_memory`。查不到快照直接失败；不做轮次推断、裁剪或种子执行记忆写入。

### 第二阶段：前端操作和验收

1. `api/session.js` 增加 `forkSession`。
2. 仅在已结束的助手回复操作栏加入“分支到新聊天”。
3. 实现二次确认弹窗与取消处理。
4. 处理 loading、错误提示、刷新列表、列表选中高亮新会话。
5. 打开新会话后定位到最后一条消息位置，并保证异步回放完成后定位仍生效。
6. 完成端到端手工验收。

### 第三阶段：可选增强

- 分支来源标识和“返回源会话”入口。
- 会话列表按分支关系聚合展示。
- 分支树、分支编号和来源消息导航。
- 请求幂等键。
- 如将来需要 USER 边界，再设计执行中记忆切点或消息级快照。

## 十二、兼容性与迁移结论

分支功能本身不需要新增列，但第二章的前置改造需要新增一张表：

- 新增 `ai_agent_execution_memory` 及其唯一索引（见 2.3），走现有增量 SQL 机制，不需要修改已有表结构。
- `ai_agent_session` 已具备创建新会话所需字段。
- `ai_agent_session_message` 已具备消息快照、请求快照、执行 ID 和事件快照字段。
- `ai_agent_memory` 已具备按新 `session_id` 写入分支记忆的能力，结构不变。
- `ai_agent_session_message_event` 不复制，因为分支只复制已经完成的历史快照。

第二章的执行记忆表是分支功能的前置条件。没有边界 AI 消息对应的执行快照时，接口明确失败。

需要同步关注的代码 import 和版本约束：

- 继续使用 AgentForge Framework `1.0.3-SNAPSHOT`。
- 分支记忆直接复制 `ChatMessageCodec` 编码后的 `content`，不需要构造或裁剪 `ChatMessage` 对象。
- 不新增 Agent Proxy 依赖；本功能本身不需要模型调用。
- Controller、Service、Mapper、DTO 的包路径保持在当前 `modules.session` 结构内，避免引入另一套协议层。

## 十三、验收标准

满足以下条件即可认为首版落地：

1. 只有已结束的 AI 回复提供“分支到新聊天”；USER 消息不提供入口，后端也拒绝 USER 边界。
2. 点击后弹出二次确认；取消不产生任何请求与数据变更。
3. 用户确认后，左侧会话列表刷新并选中高亮新会话，新会话在列表可视区域内可见。
4. 进入新会话后直接定位到最后一条消息位置（底部），输入框为空且可继续输入。
5. 服务端根据 `sourceSessionId + sourceMessageId` 创建新的会话 UUID。
6. 新会话只包含边界消息及之前的消息，边界之后的消息不出现。
7. 源会话的会话 ID、消息 ID、标题和内容均不变化。
8. 新旧会话的数据库主键和消息主键均不重复。
9. 新会话历史事件、用户资源和助手回复可以正常回放。
10. 新会话继续发送消息时，Agent 能使用复制的历史语义上下文。
11. 活动消息、等待审批消息和非法跨会话消息不能创建分支。
12. 复制失败不会留下孤立会话或不完整记忆，且前端停留在源会话、不切换选中态。
13. 关键日志不包含用户文本、资源绝对路径和敏感参数。
14. 每次执行结束后，`ai_agent_execution_memory` 都会新增（或幂等更新）一条记录，`execution_id` 与会话消息记录一致。
15. 同一会话多次执行产生多条执行记忆记录，历史执行的记忆内容可独立读取，不被后续执行覆盖。
16. 分支按 AI 消息的 `execution_id` 命中源执行记忆，响应中 `sourceExecutionId` 非空、`degradedMemory=false`。
17. 无执行记忆快照的历史会话无法从该消息分支，事务回滚且源会话不变。
18. 新会话的 `ai_agent_memory.content` 与源执行快照的 `content` 原样一致，包含当时保留的工具调用与工具结果上下文。

