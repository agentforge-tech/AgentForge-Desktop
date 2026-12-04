# AgentForge-Desktop 任务计划 Todo 列表展示设计实现方案

> 文档定位：把 AgentForge（service 端）已有的 `todoplan` 任务计划能力接到本地桌面工作台。
> 结论是「后端直接复用框架内置工具 + 前端做一次渲染期投影」，**不新增 SSE 事件、不新增数据表、不改历史回放结构**。
>
> 参考文档：`AgentForge/docs/.../Agent页面会话对话交互/Agent支持任务计划todo列表展示.md`
> 参考源码：`agentforge-framework/agentforge-agent-core/.../extend/middlewares/todoplan/`
> 目标代码：`agentforge-desktop-server`、`agentforge-desktop-ui`

---

## 一、需求与方案结论

### 1.1 背景

桌面工作台在执行多步骤任务时，目前用户只能看到思考片段和一堆工具卡片，无法感知：

- 任务一共拆成了几步；
- 每一步是待处理、进行中还是已完成；
- 当前正在执行哪一步；
- 计划是否被调整过。

AgentForge service 端已经用 `todoplan` 工具解决了这个问题：模型主动调用 `todoplan` 输出完整计划，前端解析 `tool_call` 事件里的 `inputParams.todos` 进行渲染，**不新增专用事件协议**。

### 1.2 方案结论

桌面端可以直接沿用该能力，核心结论如下：

1. **后端不重复造轮子**：`todoplan` 的 `TodoPlanTool`、`TodoPlanMiddleware`、`TodoPlanListener`、`TodoValidator`、`TodoItem` 均已存在于 `agentforge-agent-core`（1.0.2 起），桌面端直接复用；桌面只需在 `AgentRuntimeService.build(...)` 里装配工具、中间件和提示词。
2. **不新增 SSE 事件**：继续使用现有 `tool_call` 事件。桌面 `ServiceStreamingMiddleware` 已经在开始和结束阶段把 `inputParams`（即工具 arguments，包含完整 `todos`）写入事件，历史 `events` 也会持久化，回放可直接用。
3. **不新增数据表**：计划本身是「一次工具调用的入参快照」，随消息 `events` 落库即可，无需 `ai_agent_todo` 之类的表。
4. **前端采用「渲染期投影」而非「事件期替换」**：数据层始终保留原始 `tool_card`，只在发布模式（elegant）渲染时把 `todoplan` 工具卡片投影为 `TodoBoard`。这样调试模式、发布模式、历史回放、模式切换全都天然一致，不需要在不同入口各写一份替换逻辑。
5. **首版默认开启，不做强制开关**：桌面是单用户本地工作台，默认让模型具备计划能力；如需开关，用 `agentConfig.experConfig.planEnabled`（默认 true）承载，不改框架 `AgentSettings`。

### 1.3 与 AgentForge service 方案的差异

| 维度 | AgentForge service | AgentForge-Desktop |
| --- | --- | --- |
| Todo 模型/校验/工具 | 新增并维护 | **直接依赖框架已有实现** |
| 工具注册方式 | `BuildLocalToolsWithThought` / `toolService.tool(...)` | 加入现有 `LocalToolFactory.buildLocalToolsWithThought(...)` 列表 |
| Middleware 通知 | `ServiceTodoPlanListener` 打日志 | `TodoPlanListener.noop()` 或桌面日志监听器 |
| 能力开关 | `AgentCapabilityConfig.planEnabled` | 首版默认开启；可选 `experConfig.planEnabled` |
| 双模式交互 | 调试面板可切 `debug/elegant`；发布页固定 `elegant` | 工作台可切 `debug/elegant`，默认 `elegant` |
| 前端数据转换 | `applyTool` 完成时按 `detailed` 决定是否把 `tool_card` 替换成 `todo_card` | **渲染期投影**，数据不改，模式/回放自动一致 |
| 计划展示位置 | 执行过程内 | 过程时间线内（运行中自动展开）+ 可选「最新计划置顶」 |

> 双模式的详细对齐方案见 **第六章**。

---

## 二、桌面端现状盘点

### 2.1 现有工具装配（后端）

`AgentRuntimeService.build(...)` 当前只装配了两个附加工具：

```java
// agentforge-desktop-server/.../modules/agent/runtime/AgentRuntimeService.java
Map<ToolSpecification, ToolExecutor> toolSpecificationToolExecutorMap =
        LocalToolFactory.buildLocalToolsWithThought(Arrays.asList(
                new DesktopSkillTool(skillLoader, workspace.root()),
                new DesktopReadResourceTool()
        ), true);
```

内置的 `read / write / edit / glob / grep / rg / bash` 由 `HarnessAgent` / `LocalRuntime` 提供，桌面只补 `skill` 和 `read_resource`。新增 Todo 只需往这个列表里再加一个对象。

系统提示词在同一个方法里生成：

```java
String systemPrompt = DesktopAgentPrompt.render(null, skillLoader.loadSkillIndex(workspace.root()));
```

### 2.2 现有事件与渲染链路（前后端）

```text
模型返回 ToolExecutionRequest(name=todoplan, arguments={"todos":[...],"__thought":"..."})
  ↓
HarnessAgent / LocalToolExecutor 执行 TodoPlanTool.plan(todos)
  ↓
ServiceStreamingMiddleware
  ├─ beforeToolExecution        → tool_call（isFinish=false，inputParams=arguments）
  └─ afterToolExecution         → tool_call（isFinish=true，inputParams+outputResult+duration）
  ↓
SessionLifecycleMiddleware 持久化 events
  ↓
前端 ChatWorkbench.handleEvent → applyTool → message.parts.push({ type:'tool_card', toolName:'todoplan', inputParams, isFinish })
  ↓
渲染模式
  ├─ debug   → debug/ToolCard.vue（原样显示工具卡片）
  └─ elegant → modes/elegant/ElegantMessage.vue + ElegantToolItem.vue
历史会话：utils/sessionReplay.js#applyTool 走同一套 tool_card 结构
```

关键事实：

- `applyTool`（`ChatWorkbench.vue`）和 `sessionReplay.js#applyTool` 都把 `content.inputParams` 原样存进 `part`，**没有丢失 `todos`**；
- 所以前端渲染层随时可以拿到完整计划，不需要新增事件；
- 渲染层已经按模式拆成 `debug` / `elegant` 两套组件，天然适合「只在发布模式展示 TodoBoard」。

### 2.3 需要新增/修改的位置

| 层 | 文件 | 动作 |
| --- | --- | --- |
| 后端 | `AgentRuntimeService.java` | 注册 `TodoPlanTool` + `TodoPlanMiddleware` + 追加系统提示词 |
| 后端（可选） | `DesktopTodoPlanListener.java` | 计划日志监听器（也可直接用 `noop`） |
| 前端 | `src/utils/todoEventReducer.js` | 新增：解析 `tool_card` 为 `todo` 数据结构 |
| 前端 | `src/components/TodoBoard.vue` | 新增：任务计划展示组件 |
| 前端 | `src/modes/elegant/ElegantMessage.vue` | 修改：渲染期把 `todoplan` 投影为 `TodoBoard` |
| 前端（可选） | `src/constants/toolMeta.js` | 新增 `todoplan` 展示名与图标 |
| 前端（可选） | `src/utils/messageAnchors.js` | 计数/摘要适配（不影响功能） |

> **不需要改**：`ServiceStreamingMiddleware`、`SessionLifecycleMiddleware`、`sessionReplay.js`、SSE 协议、数据库。

---

## 三、总体方案

### 3.1 链路设计

```text
① 后端装配
   AgentRuntimeService.build()
     ├─ LocalToolFactory(... + new TodoPlanTool())
     ├─ systemPrompt = TodoPlanTool.appendSystemPrompt(systemPrompt)
     └─ .middleware(new TodoPlanMiddleware(listener))

② 模型执行
   ToolExecutionRequest(todoplan, {todos:[...]})
     ├─ TodoPlanTool.plan → TodoValidator.normalize → 返回 "Plan updated: x completed..."
     └─ TodoPlanMiddleware.afterToolExecution → listener（日志/监控，旁路，不影响主流程）

③ 事件透传（复用现有 tool_call）
   tool_call.content = { toolName:"todoplan", inputParams:"{\"todos\":[...]}", outputResult:"...", isFinish }

④ 前端渲染
   message.parts[y] = { type:'tool_card', toolName:'todoplan', inputParams, isFinish, ... }
     ├─ debug   → ToolCard（原样）
     └─ elegant → buildTodoCardPart(part) → TodoBoard（每次调用展示一次）
```

### 3.2 为什么不需要专用事件

`todoplan` 的入参就是完整计划，而 `tool_call` 事件已经携带渲染所需的全部数据：

- `toolName`：识别 `todoplan`；
- `inputParams`：完整 `todos`；
- `isFinish`：区分执行中/已完成；
- `events` 持久化：历史回放可用。

因此桌面端不需要新增 `todo` 事件、`TodoResult` 或协议处理器。

### 3.3 能力边界（非目标）

- 不做 `TodoStore` / revision / 跨轮状态合并；
- 不做用户手动勾选、拖动排序、编辑计划；
- 不做前端修改反向同步给模型；
- 不做顶部常驻任务面板（首版只做过程内展示，见 §5.7 可选增强）；
- 不新增数据库表。

---

## 四、后端落地

### 4.1 依赖确认

`todoplan` 位于：

```text
cloud.changlu.agentforge.agent.extend.middlewares.todoplan
├── model/        TodoItem / TodoStatus / TodoPriority
├── validation/   TodoValidator
├── tool/         TodoPlanTool
├── listener/     TodoPlanListener
└── middleware/   TodoPlanMiddleware
```

桌面 `pom.xml` 使用的 `agentforge-agent-core`（当前 `1.0.3-SNAPSHOT`）已包含该包（1.0.2 的 JAR 中即存在）。落地前先确认编译期能 import 到：

```java
import cloud.changlu.agentforge.agent.extend.middlewares.todoplan.tool.TodoPlanTool;
import cloud.changlu.agentforge.agent.extend.middlewares.todoplan.middleware.TodoPlanMiddleware;
import cloud.changlu.agentforge.agent.extend.middlewares.todoplan.listener.TodoPlanListener;
```

> 若当前基线版本不包含该包，同步升级 `agentforge.version` 即可，不需要在桌面端复制一份源码。

### 4.2 注册工具

修改 `AgentRuntimeService.build(...)`，把 `TodoPlanTool` 加入附加工具列表：

```java
Map<ToolSpecification, ToolExecutor> toolSpecificationToolExecutorMap =
        LocalToolFactory.buildLocalToolsWithThought(Arrays.asList(
                new DesktopSkillTool(skillLoader, workspace.root()),
                new DesktopReadResourceTool(),
                new TodoPlanTool()          // 新增
        ), true);
```

说明：

- `withThought=true` 会给 `todoplan` Schema 追加必填的 `__thought`，与 `skill`、`read_resource` 保持一致；执行器会忽略方法签名里没有的额外参数。
- 工具名固定为 `todoplan`，与 service 端一致，避免前端映射出现分叉。

### 4.3 系统提示词接入

`DesktopAgentPrompt.render(...)` 负责基础提示词，Todo 使用说明在 `build` 里追加，避免污染静态模板：

```java
String systemPrompt = DesktopAgentPrompt.render(
        null, skillLoader.loadSkillIndex(workspace.root()));

// 新增：追加任务计划使用说明
if (planEnabled) {
    systemPrompt = TodoPlanTool.appendSystemPrompt(systemPrompt);
}
```

`TodoPlanTool.SYSTEM_PROMPT` 以 `# 任务计划（todoplan）` 为独立标题，分节说明使用时机、执行中的计划同步和参数格式。多步骤任务开始前先规划；每完成一项任务就立即再次调用 `todoplan`，把该项设为已完成并提交包含全部任务的最新计划，不能只在文字回复中报告进度。任务取消、无法继续或计划变化时也主动更新；简单问答不调用。

框架的 `TodoPlanTool.SYSTEM_PROMPT` 还包含明确的数字参数示例：`seq`、`status`、`priority` 都是 JSON 数字，例如 `"status":2` 表示进行中，不能写成 `"status":"in_progress"`。`TodoItem.status` 是 `Integer`，字符串状态会在工具参数绑定阶段失败，尚未进入 `TodoPlanTool.plan()` 的校验逻辑。桌面实际装配会带上 `__thought` 参数，无需再追加一份桌面专属的 Todo 参数提示词。

### 4.4 Middleware 与监听器

装配中间件（仅监控/日志，旁路异常不影响主流程）：

```java
TodoPlanListener todoListener = (todos, context) -> {
    Object sessionId = context == null ? null : context.getMemoryId();
    log.info("todo plan updated, sessionId={}, total={}", sessionId, todos == null ? 0 : todos.size());
};

// ...builder 链中新增
.middleware(new TodoPlanMiddleware(todoListener))
```

若首版不需要任何观测，直接用 `new TodoPlanMiddleware(TodoPlanListener.noop())` 也可；工具本身不依赖 Middleware，去掉也不会影响 `todoplan` 执行，只是失去监控扩展点。

建议把 `TodoPlanMiddleware` 与 `ReadArtifactMiddleware` 一并放在业务中间件区，位置早于 `LoggingIAgentMiddleware` / `ServiceStreamingMiddleware`，便于日志先记录计划。它只实现 `afterToolExecution` / `afterConcurrentToolExecution`，不改变工具结果。

### 4.5 可选：能力开关

首版建议默认开启。若希望可配置，复用现有 `experConfig`（`Map<String,Object>`），不修改框架 `AgentSettings`：

```java
boolean planEnabled = true;
if (agent.experConfig != null && agent.experConfig.get("planEnabled") instanceof Boolean) {
    planEnabled = (Boolean) agent.experConfig.get("planEnabled");
}
```

前端可在「设置 → 默认 Agent 配置」加一个“任务计划”开关，写入 `experConfig.planEnabled`。开关变更后需清理该 Agent 的运行时缓存（现有 `upsertAgent` 已具备该行为），下次对话生效。

> 注意：`todoplan` 是“能力”，关掉时既不要注册工具，也不要追加提示词，两者必须同源判断，否则会出现“提示词要求规划但工具不存在”或反之。

### 4.6 事件与持久化：无需改动

`ServiceStreamingMiddleware.SessionContext`：

- `startTool(request)`：`toolCallResult.setInputParams(request.arguments())`，`isFinish=false`；
- `sendTool(request, result, failed)`：再次携带 `inputParams` + `outputResult` + `duration`，`isFinish=true`。

因此 `todoplan` 的计划数据在开始和结束时都会出现在 `tool_call` 事件里，`SessionLifecycleMiddleware` 原样持久化。**无需新增事件字段或处理器。**

---

## 五、前端落地

### 5.1 新增 `src/utils/todoEventReducer.js`

从 service 端移植，保持 `todoplan` 判定与状态映射一致：

```js
export const TODO_PLAN_TOOL_NAME = 'todoplan'

const STATUS_KEYS = { 1: 'pending', 2: 'in_progress', 3: 'completed', 4: 'cancelled' }
const PRIORITY_KEYS = { 1: 'high', 2: 'medium', 3: 'low' }

/**
 * 把 todoplan 工具卡片转换为 TodoBoard 所需的展示数据。
 * 输入 inputParams 可能是 JSON 字符串（arguments 原样）或对象，统一解析。
 */
export function buildTodoCardPart(toolPart) {
  if (!toolPart || toolPart.toolName !== TODO_PLAN_TOOL_NAME) return null
  const params = parseInputParams(toolPart.inputParams)
  if (!params || !Array.isArray(params.todos)) return null

  const todos = params.todos
    .filter((item) => item && item.content)
    .map((item) => ({
      ...item,
      statusKey: STATUS_KEYS[Number(item.status)] || 'pending',
      priorityKey: PRIORITY_KEYS[Number(item.priority)] || 'low'
    }))
    .sort((left, right) => Number(left.seq || 0) - Number(right.seq || 0))

  return {
    type: 'todo_card',
    visible: todos.length > 0,
    toolCallId: toolPart.toolCallId,
    thought: parseThought(params),
    todos,
    summary: {
      total: todos.length,
      pending: count(todos, 'pending'),
      inProgress: count(todos, 'in_progress'),
      completed: count(todos, 'completed'),
      cancelled: count(todos, 'cancelled')
    }
  }
}

function count(todos, key) {
  return todos.filter((item) => item.statusKey === key).length
}

function parseThought(params) {
  const value = params && (params.__thought || params._thought)
  return typeof value === 'string' ? value.trim() : ''
}

function parseInputParams(value) {
  if (value == null || typeof value === 'object') return value
  if (typeof value !== 'string' || !value.trim()) return null
  try {
    return JSON.parse(value)
  } catch (_error) {
    return null
  }
}
```

与 service 的差异：额外解析 `__thought`，因为桌面工具统一开了 `withThought`，可在计划头部展示本次调用意图，避免信息丢失。

### 5.2 新增 `src/components/TodoBoard.vue`

结构沿用 service 版（标题 + 进度 + 当前执行项 + 列表），视觉对齐桌面 `chat.css` 变量：

```text
┌──────────────────────────────────────────────┐
│ 任务计划   2/3 已完成  █████░░░░░ 67%    ⌄  │
├──────────────────────────────────────────────┤
│ ◐ 正在执行：接入前端任务计划                  │
│ ✓ 1  梳理需求与边界                  [高]     │
│ ✓ 2  实现 TodoPlanTool               [高]     │
│ ◐ 3  接入前端任务计划                 [高]     │
└──────────────────────────────────────────────┘
```

组件约定：

- props：`state`（`buildTodoCardPart` 结果）、`thinking`（是否仍在执行，控制标题“任务执行中/任务计划”）、`showPriority`（是否显示优先级标签，默认 true）；
  > 这里刻意不用 `detailed` 命名，避免与 AgentForge 「调试/发布」语义的 `detailed` 混淆。
- `seq` 升序展示；
- 四种状态图标/配色：pending（时钟）、in_progress（loading）、completed（勾选+删除线）、cancelled（移除+删除线）；
- 进度计算排除取消项：`effectiveTotal = total - cancelled`，`percent = completed / effectiveTotal`（`effectiveTotal=0` 时按是否已有任务给 0/100）；
- 内容单行省略，`title` 悬浮查看全文；
- 默认展开，头部可折叠；
- 样式优先使用 `chat.css` 中已抽取的颜色变量（主色靛蓝、辅助灰），与思考/工具行保持同一套视觉语言。

> 桌面已有 `styles/chat.css` 统一的配色变量（此前迭代抽取），新组件应优先复用，避免再引入一套蓝色。

### 5.3 关键取舍：渲染期投影 vs 事件期替换

service 方案是在 `applyTool` 完成时直接 `splice` 把 `tool_card` 换成 `todo_card`。桌面端**不建议照搬**，原因：

| 维度 | 事件期替换（service） | 渲染期投影（桌面推荐） |
| --- | --- | --- |
| 模式切换 | 数据已被改写，切到 debug 也回不到工具卡片 | 数据始终是原始 `tool_card`，模式切换自然生效 |
| 历史回放 | 需要在 replay 里再写一遍替换 | replay 保持原样，渲染层统一处理 |
| 数据一致性 | UI 结构与持久化结构分叉 | 持久化结构不变，UI 是纯投影 |
| 实现入口 | `ChatWorkbench.applyTool` + `sessionReplay.applyTool` 两处 | 只在 `ElegantMessage.vue` 一处 |

桌面有「调试模式 / 发布模式」实时切换，事件期替换会破坏这个能力，所以选择渲染期投影。

> 两种模式在显示器上的**最终交互效果与 AgentForge 完全对齐**（调试模式看工具卡片、发布模式看任务计划），差别只在「何时转换」：AgentForge 在事件落数据时按 `detailed` 转换，桌面在渲染时按模式投影。详见第六章。

### 5.4 接入 `modes/elegant/ElegantMessage.vue`

在该组件的 `thinkParts` computed 中做投影，模板新增 `TodoBoard` 分支：

```js
import { buildTodoCardPart } from '../../utils/todoEventReducer'
import TodoBoard from '../../components/TodoBoard.vue'

// components 增加 TodoBoard

computed: {
  thinkParts() {
    return (this.message.parts || [])
      .filter((p) => p !== this.activeResponseSegment &&
        (p.type !== 'response_segment' || String(p.content || '').trim()) &&
        (p.type === 'response_segment' || p.type === 'think' || p.type === 'tool_card' ||
         p.type === 'appended_user_message' || p.type === 'interrupt_card'))
      .map((part) => {
        // 只把“已完成的 todoplan 工具卡片”投影为任务计划
        if (part.type === 'tool_card' && part.isFinish) {
          const todo = buildTodoCardPart(part)
          if (todo && todo.visible) return { ...part, type: 'todo_card', todo }
        }
        return part
      })
  }
}
```

模板：

```html
<template v-for="(part, idx) in thinkParts">
  <ResponseSegmentBlock v-if="part.type === 'response_segment'" :key="'r' + idx" :part="part" mode="elegant" />
  <ElegantThinkItem v-else-if="part.type === 'think'" :key="'t' + idx" :part="part" />
  <TodoBoard
    v-else-if="part.type === 'todo_card'"
    :key="'td' + idx"
    :state="part.todo"
    :thinking="message.status === 'running'"
  />
  <ElegantToolItem v-else-if="part.type === 'tool_card'" :key="'c' + idx" :part="part" />
  <AppendedUserMessage v-else-if="part.type === 'appended_user_message'" :key="'a' + idx" :part="part" />
  <InterruptTraceItem v-else-if="part.type === 'interrupt_card'" :key="'i' + idx" :part="part" mode="elegant" />
</template>
```

要点：

- 用 `isFinish` 作为投影条件：执行中仍显示工具卡片，完成后替换为任务计划，与 service “执行完成后展示”一致；
- `visible=false`（`todos=[]`）时不投影，避免空面板；
- 调试模式 `DebugMessage.vue` 不改，继续用 `ToolCard`；
- 不修改 `message.parts` 原数据，模式切换 / 回放一致。

> 若希望“调用一开始就展示计划”，把条件从 `part.isFinish` 改为 `part.inputParams != null` 即可。由于模型一次传入完整计划，开始事件已具备全部 `todos`。首版建议完成后展示，减少半成品闪烁。

### 5.5 可选：`toolMeta.js` 增加 `todoplan`

发布模式下 `todoplan` 在执行中由 `ElegantToolItem` 展示，默认会显示原始工具名 `todoplan`，可在 `src/constants/toolMeta.js` 增加映射：

```js
todoplan: { label: '更新任务计划', iconKey: 'todo' }
```

并在 `modes/elegant/ElegantToolItem.vue` 增加 `iconKey === 'todo'` 的 SVG（清单/对勾图标，15×15，与其它 glyph 一致）。这不是功能必需项，但能让“执行中的 todoplan 工具卡片”更友好。

> 调试模式的 `ToolCard` 直接渲染 `part.toolName`，不受 `toolMeta` 影响；若也要中文化，需单独调整 `DebugMessage` / `ToolCard`，首版建议保持原始工具名，便于排查。

### 5.6 历史回放：无需改动

`sessionReplay.js#applyTool` 已经把 `content.inputParams`、`isFinish` 写进 `tool_card`，且 `replayMessage` 会把未完成的 `tool_card` 统一标成 `isFinish=true`。因此历史会话打开后：

- 发布模式：`ElegantMessage` 的渲染期投影自动把每个 `todoplan` 还原成一个 `TodoBoard`；
- 调试模式：仍是普通工具卡片。

每次 `todoplan` 调用对应一个 `TodoBoard`，与 service “每次调用展示一次”一致。

### 5.7 展示位置与折叠策略

`ElegantMessage` 的执行过程区默认在“运行中/等待确认”展开、结束后收叠。因此：

- **MVP**：TodoBoard 放在过程时间线内。执行中一定可见；完成后随过程折叠，用户展开仍能看到每一次计划快照（符合“每次调用展示一次”）。
- **可选增强（推荐后续）**：在 `ElegantMessage` 顶部独立渲染“最新一次有效计划”置顶卡片（从 `message.parts` 里取最后一个可投影的 `todoplan`），即使过程折叠也常驻可见。它与时间线内的历史快照不冲突：时间线保留快照，顶部展示当前态。

> 首版先做 MVP，避免一次改动过大；置顶卡片作为独立小迭代。

### 5.8 边界与降级

| 场景 | 行为 |
| --- | --- |
| 模型不调用 `todoplan` | 不产生 TodoBoard，行为与现在完全一致 |
| `inputParams` 不是合法 JSON | `buildTodoCardPart` 返回 null，保持普通工具卡片 |
| 缺 `todos` 或 `todos=[]` | 不投影，保持普通工具卡片 |
| `seq` 缺失/重复/非正 | 后端 `TodoValidator` 拒绝，工具报错；前端解析仍按 `seq` 兜底排序 |
| 多个 `in_progress` | 后端拒绝执行 |
| 内容超过 300 字 | 后端拒绝；前端单行省略展示 |
| SSE 断开 | 历史 `events` 仍能还原 `TodoBoard` |
| 实时与回放不一致 | 同源 `buildTodoCardPart` + 渲染期投影保证一致 |
| 模型并发调用多个工具 | `TodoPlanMiddleware` 并发批次只通知一次，不影响前端各自 `tool_call` |

---

## 六、调试模式与发布模式的交互设计（对齐 AgentForge）

> 本章回答一个关键问题：AgentForge 在「调试模式 / 发布模式」下对同一份消息数据做了不同展示，桌面端如何既复刻体验、又避免模式切换踩坑。

### 6.1 AgentForge 的实现事实

AgentForge 用**一个 `detailed` 布尔**贯穿实时渲染和历史回放，两种模式的差异完全由它决定：

| 入口 | 模式 | 关键实现 |
| --- | --- | --- |
| 调试面板 `AgentDebugPanel` | 可切 `debug / elegant` | `mode` 下拉；`applyTool(answer, event, this.mode === 'debug')`；`replaySession(records, this.mode === 'debug')` |
| 发布页 `PublishedAgentChatPage` | 固定 `elegant` | 模板 `mode="elegant"`；`applyTool` 不带 `detailed`（默认 false，始终转换）；`replaySession(records)` 默认 `detailed=false` |
| `DebugMessage`（debug） | 调试 | 渲染 `tool_card`，**没有 `todo_card` 分支** |
| `ElegantMessage`（elegant） | 发布 | 渲染 `todo_card` → `TodoBoard`，普通工具仍走 `ElegantToolItem` |

```js
// AgentDebugPanel.applyTool(answer, event, detailed = this.mode === 'debug')
if (part.isFinish) {
  part.finishedAt = Date.now()
  if (!detailed) {
    const todoPart = buildTodoCardPart(part)
    if (todoPart) replacePart(answer.parts, part, todoPart) // tool_card → todo_card
  }
}

// sessionReplay.applyTool(message, event, detailed = false)
if (!detailed && part.isFinish) {
  replaceWithTodoCard(message, part)
}
```

结论：

- `detailed=true`（调试）→ 保留 `tool_card`，用户看到完整入参/结果/耗时；
- `detailed=false`（发布）→ 工具完成后把 `todoplan` 的 `tool_card` 原位替换成 `todo_card`；
- `replaySession(records, detailed)` 保证历史回放与实时一致；
- 调试面板默认模式为 `debug`，发布页恒为 `elegant`。

### 6.2 桌面端现状对照

桌面与 AgentForge 的结构几乎一致，差别在于「默认模式」和「模式转换时机」：

| 维度 | AgentForge | AgentForge-Desktop |
| --- | --- | --- |
| 模式枚举 | `debug / elegant` | `debug / elegant`（`modes/index.js`） |
| 默认模式 | `debug`（service 默认调试） | **`elegant`**（桌面面向最终用户） |
| 模式入口 | 调试面板下拉；发布页固定 elegant | 工作台顶部模式切换（受“交互模式支持切换”系统开关约束） |
| 模式持久化 | `localStorage` | `localStorage`（已有） |
| 调试组件 | `DebugMessage` + `ToolCard` | `DebugMessage` + `ToolCard`（同名同构） |
| 发布组件 | `ElegantMessage` + `ElegantToolItem` + `TodoBoard` | `ElegantMessage` + `ElegantToolItem`（需补 `TodoBoard`） |
| 转换时机 | 事件/回放期按 `detailed` 转换数据 | **渲染期按模式投影**（推荐，见 §6.4） |

### 6.3 目标交互行为矩阵（与 AgentForge 对齐）

下表是落地后「用户实际看到什么」，两侧语义完全一致：

| 场景 | 调试模式 `debug` | 发布模式 `elegant` |
| --- | --- | --- |
| 思考过程 | `ThinkBlock` 完整展示 | `ElegantThinkItem`，收在可折叠过程区 |
| 普通工具（read/bash/...） | `ToolCard`：入参 / 结果 / 耗时 | `ElegantToolItem`：工具名 + 意图 + 可展开结果 |
| `todoplan` 执行中 | 工具卡片（执行中） | 工具卡片（执行中，不提前展示半成品计划） |
| `todoplan` 完成 | **仍是工具卡片**，可见 `todos` 原始入参与统计结果 | **替换为 `TodoBoard`**：进度、当前执行项、逐项状态、优先级 |
| 历史回放 | 还原为工具卡片 | 还原为每次调用一个 `TodoBoard` |
| 模式切换 | 切到 debug 仍看到工具卡片 | 切到 elegant 立即看到 `TodoBoard`，不重新请求 |
| 模型未调用 `todoplan` | 无变化 | 无变化（不产生 TodoBoard） |

> 「每次 `todoplan` 调用对应一个 `TodoBoard`」是两侧共同约定：模型每推进一次就全量更新一次计划，因此时间线里会留下多张计划快照。

### 6.4 桌面落地：渲染期投影的等价实现

桌面保留原始 `tool_card` 数据，仅在 `ElegantMessage` 渲染时投影；`DebugMessage` 完全不动。等价于把 AgentForge 的 `detailed` 从「数据转换开关」变成「渲染开关」：

```js
// ElegantMessage.vue（只在发布模式挂载）——等价于 AgentForge 的 detailed=false
if (part.type === 'tool_card' && part.isFinish) {
  const todo = buildTodoCardPart(part)
  if (todo && todo.visible) return { ...part, type: 'todo_card', todo }
}
// DebugMessage.vue（只在调试模式挂载）不写这段，等价于 detailed=true，保留 tool_card
```

这样做的收益：

- **模式切换安全**：数据始终是 `tool_card`，切到 `debug` 时 `DebugMessage` 正常渲染工具卡片，不会像“数据已被改成 `todo_card`”那样丢失；
- **回放零改动**：`sessionReplay.js` 不需要增加 `detailed` 参数，历史会话在发布模式自动投影、在调试模式自动还原为工具卡片；
- **单一入口**：只需在 `ElegantMessage` 一处投影，不必同时改 `ChatWorkbench.applyTool` 和 `sessionReplay.applyTool`；
- **与 AgentForge 视觉一致**：用户感知到的两种模式行为与 §6.3 矩阵完全相同。

#### 6.4.1 备选：完全照搬 `detailed` 事件期替换（不推荐）

若坚持与 service 代码逐行一致，可这样做：

```js
// ChatWorkbench.applyTool(answer, event, detailed = this.mode === 'debug')
if (part.isFinish && !detailed) replaceWithTodoCard(answer.parts, part)

// sessionReplay.replaySessionMessages(records, detailed = this.mode === 'debug')
```

但桌面支持**运行中随时切换模式**，而 `DebugMessage` 没有 `todo_card` 分支，一旦在发布模式下已转换、再切到调试模式，`todoplan` 卡片会被静默丢弃，必须重新拉取会话才能恢复。因此不采用。

### 6.5 默认模式与切换约定

- 桌面默认 `elegant`（发布模式），符合桌面工作台面向最终用户的定位；不改成 service 的 `debug` 默认值。
- 模式切换只重新渲染当前消息，不重新请求后端；切换结果写入 `localStorage`，与现有行为一致。
- 「交互模式支持切换」系统开关关闭时，工作台不展示模式入口，固定使用默认 `elegant`；此时 `todoplan` 始终展示为 `TodoBoard`。
- 历史会话打开时按当前模式渲染，切换模式后无需重新加载。

### 6.6 双模式验收

1. 调试模式：`todoplan` 展示为工具卡片，可展开查看 `todos` 原始入参与 `"Plan updated..."` 结果；
2. 发布模式：`todoplan` 完成后展示 `TodoBoard`，进度/状态/优先级正确；
3. 运行中从发布切到调试、再切回发布，`todoplan` 展示正确且无需重新请求；
4. 历史会话在两种模式下分别还原为工具卡片 / TodoBoard；
5. 关闭模式切换开关时，仅保留发布模式展示，行为正确。

---

## 七、数据结构与映射

### 7.1 投影后的数据结构

```js
{
  type: 'todo_card',
  visible: true,
  toolCallId: 'call_1',
  thought: '拆分并推进三步计划',
  todos: [
    { seq: 1, content: '梳理需求与边界', status: 3, priority: 1, statusKey: 'completed', priorityKey: 'high' },
    { seq: 2, content: '实现 TodoPlanTool', status: 2, priority: 1, statusKey: 'in_progress', priorityKey: 'high' }
  ],
  summary: { total: 3, pending: 0, inProgress: 1, completed: 2, cancelled: 0 }
}
```

### 7.2 状态/优先级映射

| status | statusKey | 展示 |
| --- | --- | --- |
| 1 | pending | 时钟，弱化灰 |
| 2 | in_progress | loading，主色高亮 |
| 3 | completed | 勾选，删除线，绿 |
| 4 | cancelled | 移除图标，删除线，更弱灰 |

| priority | priorityKey | 标签 |
| --- | --- | --- |
| 1 | high | 高 |
| 2 | medium | 中 |
| 3 | low | 低 |

### 7.3 进度计算

```text
effectiveTotal = total - cancelled
percent = effectiveTotal === 0
  ? (total ? 100 : 0)
  : Math.min(100, Math.round(completed / effectiveTotal * 100))
```

---

## 八、测试方案

### 8.1 后端

- 编译期确认可 import `todoplan` 包；
- 调用 `LocalToolFactory.buildLocalToolsWithThought(Arrays.asList(new TodoPlanTool()), true)` 后，工具映射中存在 `todoplan`；
- 通过执行器调用 `plan`：合法计划返回 `"Plan updated: ..."` 统计正确；
- 非法入参（>30 项、seq 重复、多个 in_progress、content 超长）返回校验错误；
- `TodoPlanMiddleware`：只在 `todoplan` 时通知、并发批次只通知一次、监听器异常不影响主流程；
- 系统提示词：开关开启时包含 `TodoPlanTool.SYSTEM_PROMPT`，关闭时不包含；
- 桌面集成：一次真实对话触发 `todoplan`，服务端日志出现 plan 记录，SSE 出现带 `inputParams.todos` 的 `tool_call`。

> 框架侧 `TodoValidatorTest`、`TodoPlanToolTest` 已存在，桌面无需重复造单测，重点补“装配 + 事件 + 渲染”的集成验证。

### 8.2 前端

- 发布模式：`todoplan` 工具完成后渲染 `TodoBoard`；调试模式仍是工具卡片；
- 调试模式可展开查看 `todos` 原始入参与 `"Plan updated..."` 结果；
- 模式来回切换不重新请求，展示正确切换（切到调试不会丢失计划）；
- 关闭「交互模式支持切换」系统开关时固定发布模式，展示正确；
- 每次 `todoplan` 调用对应一个 TodoBoard；
- 历史会话打开后与实时展示一致，且跟随当前模式；
- `seq` 升序；
- `todos=[]` / 非法入参不渲染；
- 进度百分比排除取消项；
- 内容超长单行省略且悬浮可看全文。

### 8.3 验收用例

1. 说“帮我完成一个三步任务”，观察过程中出现任务计划卡片；
2. 进度条随每次 `todoplan` 更新前进；
3. 切到调试模式看到 `todoplan` 工具卡片（可看原始入参与结果），切回发布模式看到 TodoBoard；
4. 运行中反复切换模式，计划展示始终正确且不触发重新请求；
5. 刷新页面重开该会话，两种模式展示均正确复现；
6. 关闭模式切换开关后仅保留发布模式，展示正确；
7. 简单单步问答不出现 TodoBoard。

---

## 九、实施拆分与顺序

### 第一阶段：后端接入（0.5 天）

1. `AgentRuntimeService` 注册 `TodoPlanTool`；
2. 追加 `TodoPlanTool.appendSystemPrompt(...)`；
3. 装配 `TodoPlanMiddleware`（先用 `noop` 或日志监听器）；
4. 跑通一次真实 `todoplan` 调用。

### 第二阶段：前端展示 MVP（1 天）

1. 新增 `src/utils/todoEventReducer.js`；
2. 新增 `src/components/TodoBoard.vue`（复用 `chat.css` 变量）；
3. `ElegantMessage.vue` 渲染期投影；
4. （可选）`toolMeta.js` 增加 `todoplan`。

### 第三阶段：验证与打磨（0.5 天）

1. 模式切换 / 历史回放验证；
2. 边界用例（空计划、非法入参、取消项）；
3. （可选）配置开关 `experConfig.planEnabled`；
4. （可选）最新计划置顶卡片。

---

## 十、验收标准

1. 发布模式下，模型调用 `todoplan` 后展示任务计划列表，含序号、状态、优先级、完成进度；
2. 调试模式下保持普通工具卡片，不破坏现有调试体验；
3. 实时与历史回放展示一致，且可随模式切换正确变化；
4. 不新增 SSE 事件、不新增数据库表、不改动现有事件回放结构；
5. 未调用 `todoplan` 的会话行为与现在完全一致；
6. 计划异常（空/非法/超限）后端拦截、前端安全降级，不影响主流程。

---

## 十一、风险与兼容性

| 风险 | 影响 | 对策 |
| --- | --- | --- |
| 基线版本不含 `todoplan` | 编译失败 | 确认/升级 `agentforge.version`，1.0.2 起已包含 |
| `withThought` 追加 `__thought` | 模型多输出一个参数 | 执行器忽略未知参数；前端在计划头部展示意图 |
| 事件期替换导致模式切换异常 | 调试模式看不到工具卡片 | 采用渲染期投影，不改数据 |
| `ElegantMessage` 折叠后看不到计划 | 完成后需展开 | MVP 接受；可选置顶最新计划 |
| 模型不调用工具 | 无计划展示 | 属预期降级；提示词已约束多步骤场景 |
| 计划被并发多次调用 | 展示多张计划卡片 | 符合“每次调用展示一次”；`Middleware` 并发只通知一次 |
| 非法 `inputParams` | 渲染异常 | `buildTodoCardPart` 全量容错并返回 null |

---

## 附录：文件清单

### 后端（改）

```text
agentforge-desktop-server/src/main/java/cloud/changlu/agentforge/desktop/modules/agent/runtime/AgentRuntimeService.java
```

### 后端（可选新增）

```text
agentforge-desktop-server/src/main/java/cloud/changlu/agentforge/desktop/modules/agent/todo/DesktopTodoPlanListener.java
```

### 前端（新增）

```text
agentforge-desktop-ui/src/utils/todoEventReducer.js
agentforge-desktop-ui/src/components/TodoBoard.vue
```

### 前端（改）

```text
agentforge-desktop-ui/src/modes/elegant/ElegantMessage.vue
agentforge-desktop-ui/src/constants/toolMeta.js            # 可选
agentforge-desktop-ui/src/modes/elegant/ElegantToolItem.vue # 可选：todo 图标
```

---

整理者：长路　创建时间：2026.12.04　更新时间：2026.12.04
