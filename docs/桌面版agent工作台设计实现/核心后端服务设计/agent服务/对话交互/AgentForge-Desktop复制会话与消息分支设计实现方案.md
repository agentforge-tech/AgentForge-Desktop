# AgentForge-Desktop 复制会话与消息分支设计实现方案

> 日期：2026-12-01  
> 适用版本：AgentForge-Desktop；AgentForge Framework 1.0.3-SNAPSHOT  
> 目标：支持用户从某条历史消息创建一个新的分支会话，新会话保留所选消息及之前的对话上下文，并可以在新会话中继续验证另一种问题情况。

## 一、需求理解与方案结论

### 1.1 业务场景

当一个会话已经积累了较长的分析过程，用户可能希望从某个历史节点开始验证另一种方案。例如：

1. 原会话已经完成了一条问题的分析。
2. 用户在某条用户消息或助手回复处点击“从此处创建分支”。
3. 系统使用原会话的 `sessionId` 和选中的 `messageId` 创建一个新的会话。
4. 新会话复制选中消息以及它之前的所有消息，但不复制选中消息之后的内容。
5. 新会话拥有新的会话 ID 和新的消息 ID，原会话保持不变。
6. 用户进入新会话后继续输入，Agent 能够基于复制的历史上下文继续工作。

这与 ChatGPT 的“从此处开始一个新聊天”类似，本质是一个以历史消息为边界的会话分叉（fork），不是简单的会话重命名或页面复制。

### 1.2 方案结论

首版采用“服务端事务复制 + 新会话记忆初始化 + 前端跳转新会话”的方案：

1. 新增 `POST /api/agent/sessions/fork` 接口。
2. 请求传入源会话和边界消息，服务端校验消息归属、删除状态和可复制状态。
3. 生成新的 UUID `session_id`，复制源会话的 Agent、模型、工作空间和上下文配置。
4. 按 `seq_num <= 选中消息.seq_num` 复制会话消息，所有复制记录生成新的数据库主键。
5. `execution_id` 清空，复制消息视为历史快照，不复用旧任务执行实例。
6. 不复制 `ai_agent_session_message_event` 流事件表；历史回放依赖消息表中的 `events` 快照，新的执行不会复用旧消息事件流。
7. 从源会话的 `ChatMemoryStore` 读取并裁剪一份 `List<ChatMessage>`，以新的 `session_id` 写入目标记忆，保证分支后的第一条新消息可以继续使用历史上下文。
8. 前端在发起请求前弹出二次确认；用户确认后调用接口，成功后刷新左侧会话列表、在列表中选中并高亮新会话，然后打开新会话并直接定位到消息末尾（最后一条消息位置）。

首版不引入新的会话表字段，不改变 AgentForge Framework 的接口，也不把复制逻辑放入 Agent Proxy。复制会话是一次性本地数据操作，属于 Desktop Session Service 和 Model/Agent Runtime 的组合能力。

## 二、前置改造：Agent 记忆跟随执行 ID

> 本章是复制会话能力的前置基础。没有这一步，分支只能靠「第 N 个 USER 消息」推断记忆边界，
> 无法复现「历史上某次对话那一刻 Agent 真正持有的上下文」。本章改造与分支功能解耦，
> 但分支的精确克隆依赖它。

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
    boundary_seq_num INTEGER          DEFAULT NULL, -- 快照时的最大 seq_num，分支定位用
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
- `boundary_seq_num` 是分支定位的关键：用它在源会话中查找「边界消息所属的那次执行」。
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
| `boundary_seq_num` | 按 `memory_id` 查 `MAX(seq_num)`，或从扩展字段取 |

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

前端 `sessionReplay.js` 已经使用消息记录的 `id` 作为助手消息的 `messageId`，因此接口返回复制后的消息 ID 后，前端无需额外构造临时 ID。

### 3.3 Agent 记忆现状

桌面端使用：

```text
MessageWindowChatMemoryProvider
    -> SqliteChatMemoryStore
    -> ai_agent_memory(memory_id = session_id)
```

`ai_agent_memory.content` 保存的是 AgentForge `ChatMessage` 列表，而不是 `ai_agent_session_message` 的逐条外键引用。它可以恢复完整 Agent 消息链，但当前结构无法直接根据某个 `messageId` 找到对应的记忆列表边界。

因此不能只复制会话消息表：如果新会话的 `ai_agent_memory` 为空，页面虽然能显示复制后的历史记录，但用户在分支中发送第一条消息时，Agent 可能无法获得这些历史内容。复制 `ChatMessage` 记忆上下文是首版主流程的一部分，不是后续可选优化。会话消息表负责页面展示和边界定位，`ai_agent_memory` 负责 Agent 实际继续对话。

## 四、总体流程

```mermaid
sequenceDiagram
    participant U as ChatWorkbench
    participant C as AgentSessionController
    participant S as AgentSessionService
    participant DB as SQLite
    participant M as SqliteChatMemoryStore
    participant R as AgentRuntimeService

    U->>U: 点击“从此处分支”，弹出二次确认
    U->>C: 用户确认后 POST /api/agent/sessions/fork
    C->>S: forkSession(sourceSessionPk, sourceMessageId)
    S->>DB: 查询源会话与边界消息
    S->>DB: 校验消息归属、状态、删除标记
    S->>DB: 创建新的 session_id 和会话记录
    S->>DB: 复制 seq <= 边界的消息快照
    S->>M: 用复制后的对话消息初始化 targetSessionKey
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
| `sourceMessageId` | `Long` | 是 | 源会话中用户选中的消息主键 |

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
| `sourceExecutionId` | 本次分支取用的源执行记忆所属 `execution_id`；回退到轮次推断时为空 |
| `degradedMemory` | `true` 表示未取到执行记忆快照、走了轮次推断兜底，上下文可能不精确 |

前端不应把 `degradedMemory=true` 当成失败，但可在日志或埋点中记录，便于排查分支对话质量异常。

### 5.3 错误语义

首版沿用当前桌面端的参数异常风格，同时建议在全局异常处理层补充明确的业务错误码：

| 场景 | 建议状态 | 错误提示 |
| --- | --- | --- |
| 源会话不存在或已删除 | 404 | `源会话不存在或已被删除` |
| 消息不存在、已删除或不属于源会话 | 400/404 | `消息不属于源会话` |
| 选中消息仍在生成或等待审批 | 409 | `当前消息尚未完成，暂不能创建分支` |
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
| 4 | AI | 是 |
| 5 | USER | 选中，复制 |
| 6 | AI | 否 |
| 7 | USER | 否 |

选择用户消息时，分支会停在一个用户问题之后，用户可以在新会话中直接提交新的验证问题；选择 AI 消息时，分支会保留该轮已经完成的助手回复。

### 6.2 允许的消息状态

建议允许复制：

- 用户消息：当前初始化时为 `SUCCEEDED`，允许复制。
- AI 消息：`SUCCEEDED`、`FAILED`、`CANCELLED`、`TIMEOUT_CANCELLED`。

建议拒绝复制：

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

每条复制消息必须重新插入，不能直接修改源消息的 `session_id`：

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
│   └── AgentSessionMessageMapper.java       # 新增按 seq 查询、复制插入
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

    List<AgentSessionMessagePojo> sourceMessages =
            messageMapper.selectBySessionIdUntil(source.getId(), boundary.getSeqNum());

    AgentSessionPojo target = buildForkedSession(source);
    sessionMapper.insert(target);

    List<AgentSessionMessagePojo> copied = new ArrayList<>(sourceMessages.size());
    for (AgentSessionMessagePojo sourceMessage : sourceMessages) {
        AgentSessionMessagePojo targetMessage = copyAsHistory(sourceMessage, target.getId());
        messageMapper.insertForked(targetMessage);
        copied.add(targetMessage);
    }

    memoryService.initializeFromSessionMessages(target, copied);
    return buildForkResult(source, boundary, target, copied);
}
```

实际实现中需要注意：

1. 先校验边界消息的 `session_id` 等于源会话主键，再按 `seq_num` 查询，防止跨会话伪造边界。
2. 查询和插入都只处理 `is_deleted = 0` 的记录。
3. 源会话可以在复制时继续产生后续消息，复制范围只由已经读取并校验的边界序号决定。
4. 新会话插入成功但消息或记忆写入失败时，事务必须回滚。
5. 复制完成后不修改源会话的标题、状态、消息和记忆。
6. Controller 只负责参数校验和调用 Service，不在 Controller 中做循环复制。

### 7.3 Mapper 设计

建议新增以下方法：

```java
@Select("SELECT * FROM ai_agent_session_message "
        + "WHERE session_id=#{sessionId} AND seq_num <= #{maxSeqNum} "
        + "AND is_deleted=0 ORDER BY seq_num ASC")
List<AgentSessionMessagePojo> selectBySessionIdUntil(
        @Param("sessionId") Long sessionId,
        @Param("maxSeqNum") Integer maxSeqNum);

@Insert("INSERT INTO ai_agent_session_message("
        + "session_id,seq_num,role_type,status,started_at,finished_at,elapsed_ms,model_id,"
        + "content,events,req,execution_id,create_user_id,is_deleted,create_time,modify_time)"
        + " VALUES(#{sessionId},#{seqNum},#{roleType},#{status},#{startedAt},#{finishedAt},"
        + "#{elapsedMs},#{modelId},#{content},#{events},#{req},#{executionId},#{createUserId},"
        + "#{isDeleted},#{createTime},#{modifyTime})")
@Options(useGeneratedKeys = true, keyProperty = "id")
int insertForked(AgentSessionMessagePojo pojo);
```

`insertForked` 单独存在是为了显式写入 `execution_id = null`，避免后续表结构或默认值变化时误复用旧执行实例。会话插入可以复用 `AgentSessionMapper.insert`，但要确保 `context`、工作空间字段和新 `session_id` 都被写入。

### 7.4 分支记忆的真实切换与拷贝

这是本功能能否真正“继续对话”的关键步骤。分支不是复制页面上的一段文本，而是**把源会话某一时刻 Agent 真实持有的 `ChatMessage` 上下文，切换到新会话的新 `memory_id` 上**。

#### 7.4.1 为什么必须做「切换」

Agent 后续推理读的是 `ai_agent_memory` 中 `memory_id = 新会话 UUID` 的记录。如果这一步没做或做错：

- 页面能看到复制的历史，但用户在分支里发第一条消息时，模型拿不到任何上下文；
- 或者拿到的是错误的上下文（轮次错位），表现为「答非所问」，且没有任何报错，属于最危险的静默错误。

因此记忆初始化与「建会话」「复制消息」必须在**同一个事务**内完成，任一步失败整体回滚。

#### 7.4.2 首版基线：按 USER 轮次裁剪当前记忆

在没有执行记忆表的早期实现中，只能基于会话当前记忆做轮次推断：

1. 用源会话 `sourceSessionKey` 调用 `SqliteChatMemoryStore.getMessagesStrict(sourceSessionKey)`。
2. 按源消息表的 `seq_num` 与 `role_type` 计算边界落在第几个 USER 轮次。
3. 系统消息始终保留在头部，不参与轮次计数。
4. 选中 USER 消息：裁剪到该 USER `ChatMessage` 为止。
5. 选中 AI 消息：裁剪到该轮 AI 的最后一条消息为止，该轮内的工具调用与工具结果一并保留。
6. 通过 `replaceMessagesStrict(targetSessionKey, trimmed)` 写入新 UUID 对应的 `memory_id`。

该路径保留为**兜底方案**，仅在源会话缺少执行记忆记录时使用。

#### 7.4.3 增强路径：按 executionId 精确切换（推荐）

依赖第二章的 `ai_agent_execution_memory`。因为产品约束是「运行结束后才允许克隆」，此时源执行记忆必然是稳定终态，可直接精确取用，不再需要轮次推断。

**第一步：定位边界消息所属的执行**

```sql
SELECT * FROM ai_agent_execution_memory
 WHERE memory_id = #{sourceSessionKey}
   AND boundary_seq_num >= #{boundarySeqNum}
 ORDER BY boundary_seq_num ASC
 LIMIT 1;
```

选择 `boundary_seq_num >= 边界序号` 中**最小**的一条，即「第一个覆盖了边界消息的执行」。它的记忆快照里一定包含边界消息及其之前的内容。

若查不到（功能上线前的历史会话），回退到 7.4.2 的轮次推断路径，并在响应中标记 `degradedMemory=true`。

**第二步：在快照内精确定位切点**

执行记忆里的 `content` 与 `ai_agent_memory` 同构，但此时**已经知道它属于哪次执行、覆盖到哪个 `seq_num`**，可以直接按边界消息在快照中的位置切分，不再靠「第 N 个 USER」猜。

切分规则与 7.4.2 一致（USER 边界保留到该 USER，AI 边界保留整轮），但输入是**确定的快照**而非推断结果。

**第三步：写入目标会话的两处**

```text
1) ai_agent_memory(targetSessionKey, trimmedContent)          -- 供运行时读取，必须写
2) ai_agent_execution_memory(targetSessionKey, seedExecutionId,
                              trimmedContent, boundary_seq_num) -- 保留血缘，可选但推荐
```

第 2 步的意义：新会话的第一条消息执行时，中间件会以新的 `execution_id` 再写一行；而这一行作为「分支起点」的种子记录，让新会话的执行记忆链从分支点开始可追溯，而不是从空开始。

**第四步：目标会话首次执行**

用户在分支里发送第一条消息时，`ChatTaskServiceImpl` 仍以 `memoryId = targetSessionKey` 读取记忆——此时读到的正是第三步写入的 `trimmedContent`，从而与源会话在边界处完全一致。

#### 7.4.4 切换与拷贝的区别

这两件事容易混淆，必须区分：

| 动作 | 含义 | 本方案做法 |
| --- | --- | --- |
| **切换 memoryId** | 让后续推理读写新的 `memory_id` | 依赖 `ai_agent_session.session_id` 本身就是新 UUID，天然切换 |
| **拷贝记忆内容** | 把边界前的 `ChatMessage` 搬到新 `memory_id` 下 | `replaceMessagesStrict` 写入目标行 |
| **保留历史血缘** | 记录这段记忆来自哪次执行 | 写一条 `ai_agent_execution_memory` 种子行 |

不做「切换」只做「拷贝」→ 上下文错位；不做「拷贝」只做「切换」→ 新会话失忆。

#### 7.4.5 ChatMessage 与数据库消息的边界映射

`ai_agent_memory.content` 只保存 `ChatMessage` 数组，没有逐条记录 `session_message_id`，这是轮次推断的根源。使用执行记忆表后问题大幅缓解，但两者仍需明确对应关系：

- 数据库每条 USER 记录对应记忆中的下一个 `ChatMessageType.USER`；
- 选中 AI 时，切点取该 AI 所属轮次之后的**下一个 USER 之前**，保留本轮全部 AI、工具调用与工具结果；
- SYSTEM 消息不参与轮次计数，始终保留在记忆头部。

无法精确截断时的处理，按优先级：

1. 返回明确错误：`当前消息已超出 Agent 记忆窗口，无法精确创建分支`，避免静默生成错误上下文；
2. 基于消息快照构造降级语义记忆，但必须在响应与日志中标记 `degradedMemory=true`；
3. 长期方案：在 memory snapshot 中增加消息边界元数据，让每个 `ChatMessage` 直接关联桌面消息 ID，从根本上消除推断。

#### 7.4.6 工具调用消息的处理

`ai_agent_session_message.events` 可完整回放工具卡片，但不是 `ChatMessage` 列表的直接映射。复制时两者职责分离：

- 页面历史展示：保留并复制 `events`，工具调用过程正常展示；
- Agent 继续执行：直接复制 `ChatMessage` 快照中的 AI、工具调用与工具结果上下文，不把旧工具结果重新当作活动任务执行；
- 复制消息表的 `events` JSON 只服务页面回放，不作为新任务的事件流；
- 不复制旧的 HITL 请求与 `execution_id`，HITL 活动消息也不能作为分支边界。

#### 7.4.7 失败处理

记忆初始化失败时整个 fork 事务必须失败，不返回「能展示历史但无法正确继续对话」的半成品分支。日志记录：

```text
sourceSessionPk、sourceMessageId、targetSessionPk、copiedMessageCount、sourceExecutionId、degradedMemory、异常类型
```

不记录用户原始消息、资源绝对路径或完整 Agent Prompt。

`SqliteChatMemoryStore` 的默认方法会捕获异常后返回空结果，这种容错语义不适合 fork。分支流程必须使用严格版本 `getMessagesStrict()` / `replaceMessagesStrict()`，解码或写入失败直接抛出，让外层 `@Transactional` 回滚会话、消息与记忆写入。

## 八、前端交互设计

### 8.1 操作入口

在每条历史消息的操作栏增加“从此处分支”按钮：

- 用户消息和已完成的助手消息都支持。
- 流式生成中的助手消息、等待审批消息、停止收口中的消息不展示或置灰。
- 源会话正在生成其他后续消息时，仍可以从更早的已完成消息分支。
- 当前消息没有后端 `messageId` 时不允许操作，避免对临时消息发起无效请求。

建议按钮文案：`从此处分支`；Tooltip 可以说明：`复制此消息及之前的对话，创建新会话`。

### 8.2 二次确认

分支会新增一条会话记录，属于用户可见的数据新增操作，点击按钮后必须经过二次确认，避免误触产生冗余分支会话。

确认交互要求：

- 标题：`从该消息创建分支会话？`
- 正文：`将复制该消息及之前的 N 条消息创建一个新会话，原会话保持不变。`其中 `N` 由当前消息的 `seq_num` 或已加载消息列表计算，不在前端硬编码。
- 边界预览：展示所选消息的角色（`你` / `助手`）和内容摘要（单行截断），让用户确认分支位置正确。
- 按钮：主按钮 `创建分支`，次按钮 `取消`；默认焦点落在 `取消`，避免回车误触发。
- 点击 `取消` 或按 `Esc`：不发送任何请求，不改变当前会话、左侧列表和消息滚动位置，按钮立即退出 loading。

用户确认前不发起接口调用；确认后关闭弹窗、按钮进入 loading，直到接口返回，期间不允许再次弹出确认框。

### 8.3 前端调用链

```text
ChatWorkbench.vue
  -> forkFromMessage(message)
  -> 打开二次确认弹窗（展示边界消息预览）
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
2. 选中 USER 消息时，只复制到该用户消息，不复制后面的 AI 占位消息。
3. 目标会话生成新的 `id` 和 UUID `session_id`。
4. 复制消息 ID 全部重新生成，源消息 ID 不被复用。
5. 复制消息的 `execution_id` 为空。
6. 源消息不属于源会话时拒绝。
7. 源会话不存在、已删除时拒绝。
8. `CREATED`、`RUNNING`、`CANCELLING`、`WAITING_HITL` 边界消息拒绝。
9. 复制消息或记忆初始化失败时事务回滚。
10. 新会话继承 Agent、模型、工作空间和 context，但状态为 `IDLE`、置顶序号为 `0`。
11. 新会话记忆包含边界之前的用户/助手语义消息。
12. 源会话继续追加新消息时，本次分支不包含边界之后的内容。
13. 存在执行记忆快照时，优先按 `boundary_seq_num` 定位，返回的 `sourceExecutionId` 非空。
14. 无执行记忆快照时，回退轮次推断，且 `degradedMemory=true`。
15. 执行记忆的 UPSERT 幂等：同一 `(memory_id, execution_id)` 重复收口不产生重复行。
16. HITL 中断时也会写入 `state=INTERRUPTED` 的执行记忆。

### 10.2 Mapper / SQLite 集成测试

使用临时 SQLite 数据库验证：

- `seq_num` 范围查询顺序正确。
- 复制后新会话消息数量与 `copiedMessageCount` 一致。
- `events`、`req`、资源快照未被截断。
- 新消息不出现在源会话中。
- `ai_agent_memory` 的 `memory_id` 使用目标 UUID，而不是目标数据库主键。
- 事务回滚后不存在孤立的目标会话。
- `ai_agent_execution_memory` 唯一索引生效，重复执行为 UPDATE 而非新增行。
- 分支后目标会话写入「边界前记忆」的 `ai_agent_memory` 行，内容与源执行快照切分结果一致。
- 分支种子执行记忆行的 `memory_id` 为新会话 UUID，`content` 与目标 `ai_agent_memory` 一致。

### 10.3 前端验收用例

1. 三轮完整对话，从第一条用户消息分支，验证新会话只有第一条用户消息。
2. 从第一轮 AI 回复分支，验证第一轮完整问答可见。
3. 从中间消息分支，验证后续原消息不出现。
4. 新分支继续发送问题，Agent 能引用复制历史回答。
5. 原会话和新会话的消息 ID、会话 ID 均不同。
6. 正在输出、等待审批和停止收口时，分支按钮不可用。
7. 连续点击按钮时不会错误切换到多个新会话。
8. 复制包含本地文件资源的用户消息，历史资源展示正常，日志不泄露绝对路径。
9. 源会话有后台标题生成时，分支标题仍由分支规则控制，不被标题任务覆盖。
10. 点击“从此处分支”后弹出二次确认，确认框展示正确的复制条数和边界消息摘要。
11. 二次确认中点击“取消”或按 `Esc`，不产生请求、不新增会话、当前会话与滚动位置保持不变。
12. 确认后左侧列表完成刷新，新会话处于选中高亮状态，并在列表可视区域内可见。
13. 进入新会话时直接定位到最后一条消息位置（底部），而非顶部或中途位置。
14. 连续快速点击确认按钮只产生一个分支会话。

## 十一、实施拆分与落地顺序

建议按以下顺序实现：

### 第零阶段：Agent 记忆跟随执行 ID（前置基础）

本章第二章的改造，建议先于分支功能落地，或者至少与分支功能同批上线。

1. 新增增量 SQL：`ai_agent_execution_memory` 表与 `(memory_id, execution_id)` 唯一索引。
2. 新增 `AgentExecutionMemoryPojo` 与 `AgentExecutionMemoryMapper`（UPSERT 写入、按 `boundary_seq_num` 定位查询）。
3. 新增 `ExecutionMemorySnapshotMiddleware`，在 `onStop` / `onStopWithError` / `onInterruptRequested` 落库。
4. 在 `AgentRuntimeService.build()` 的 `.middleware(...)` 链中装配。
5. 验证：一次完整执行结束后，执行记忆表新增一行且 `content` 与 `ai_agent_memory` 一致。
6. 验证：同一 `execution_id` 重复收口不产生重复行。

该阶段不改 `ChatTaskServiceImpl` 的 `memoryId` 取值，运行时不感知变化，风险可控。

### 第一阶段：后端会话、消息和 ChatMessage 记忆复制

1. 新增 `SessionForkReq`、`SessionForkVo`（含 `sourceExecutionId`、`degradedMemory`）。
2. 新增 `AgentSessionController.fork()`。
3. 扩展 `AgentSessionMessageMapper` 的边界查询和复制插入。
4. 在 `AgentSessionService` 实现事务复制。
5. 完成源会话、边界消息、状态和归属校验。
6. 新增 `SessionForkMemoryService`，复制并裁剪源 `List<ChatMessage>`。
7. 使用目标 UUID 写入新的 `ai_agent_memory.memory_id`。
8. 补充工具调用、图片/资源请求和窗口裁剪测试。
9. 验证分支后的第一条消息可以使用历史上下文。

会话记录、历史消息和 ChatMessage 记忆必须在同一事务语义下完成；不能先返回一个只有页面历史而没有 Agent 记忆的分支。

在第一阶段内，`SessionForkMemoryService` 应按以下优先级取记忆：

1. 优先查 `ai_agent_execution_memory`，用 `boundary_seq_num >= 边界序号` 中最小的一条作为源快照；
2. 在快照内按 USER / AI 边界精确切分，写入目标 `ai_agent_memory`；
3. 同时写一条目标会话的种子执行记忆行，保留分支血缘；
4. 查不到快照时回退 7.4.2 的轮次推断，并在响应中标记 `degradedMemory=true`。

### 第二阶段：前端操作和验收

1. `api/session.js` 增加 `forkSession`。
2. 在用户消息和助手消息操作栏加入“从此处分支”。
3. 实现二次确认弹窗：复制条数与边界消息摘要、默认焦点与 `Esc` 取消。
4. 处理 loading、错误提示、刷新列表、列表选中高亮新会话。
5. 打开新会话后定位到最后一条消息位置，并保证异步回放完成后定位仍生效。
6. 完成端到端手工验收。

### 第三阶段：可选增强

- 分支来源标识和“返回源会话”入口。
- 会话列表按分支关系聚合展示。
- 分支树、分支编号和来源消息导航。
- 请求幂等键。
- AgentForge Framework 增加带消息边界的 memory snapshot API，精确复制工具调用链和多模态消息。

## 十二、兼容性与迁移结论

分支功能本身不需要新增列，但第二章的前置改造需要新增一张表：

- 新增 `ai_agent_execution_memory` 及其唯一索引（见 2.3），走现有增量 SQL 机制，不需要修改已有表结构。
- `ai_agent_session` 已具备创建新会话所需字段。
- `ai_agent_session_message` 已具备消息快照、请求快照、执行 ID 和事件快照字段。
- `ai_agent_memory` 已具备按新 `session_id` 写入分支记忆的能力，结构不变。
- `ai_agent_session_message_event` 不复制，因为分支只复制已经完成的历史快照。

若不实施第二章前置改造，分支功能可以独立上线，但记忆边界只能走 7.4.2 的轮次推断，精度受限。

需要同步关注的代码 import 和版本约束：

- 继续使用 AgentForge Framework `1.0.3-SNAPSHOT`。
- 分支记忆使用当前 1.0.3 的 `ChatMessage`、`UserMessage`、`AiMessage` 和 `ChatMemoryStore` 包路径。
- 不新增 Agent Proxy 依赖；本功能本身不需要模型调用。
- Controller、Service、Mapper、DTO 的包路径保持在当前 `modules.session` 结构内，避免引入另一套协议层。

## 十三、验收标准

满足以下条件即可认为首版落地：

1. 用户可以对历史用户消息或已完成 AI 消息点击“从此处分支”。
2. 点击后弹出二次确认，确认框展示复制条数和边界消息摘要；取消不产生任何请求与数据变更。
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
16. 分支时优先按 `boundary_seq_num` 命中源执行记忆，响应中 `sourceExecutionId` 非空、`degradedMemory=false`。
17. 无执行记忆快照的历史会话仍可分支，走轮次推断兜底并标记 `degradedMemory=true`，不报错。
18. 新会话的 `ai_agent_memory` 内容与「源执行快照按边界切分」的结果完全一致，包含工具调用与工具结果上下文。

