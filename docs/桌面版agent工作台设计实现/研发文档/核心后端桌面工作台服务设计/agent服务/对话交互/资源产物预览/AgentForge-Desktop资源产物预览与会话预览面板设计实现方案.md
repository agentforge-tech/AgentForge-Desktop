# AgentForge-Desktop 资源产物预览与会话预览面板设计实现方案

> 文档定位：在桌面工作台现有对话、工具、SSE 事件与会话体系上，新增「资源产物预览」能力。
>
> 核心链路：Agent 通过内置 `preview` 工具声明需要展示的资源 → 中间件统一收集 → 结束前推送 `preview` 事件 → 前端在 AI 消息产物卡片 / 右侧预览面板中快捷查看 → 会话预览面板状态通过 `ai_agent_session_preview` 表记忆。
>
> 目标代码：`agentforge-desktop-server`、`agentforge-desktop-ui`
>
> 参考交互图：AI 消息内产物卡片、右侧分屏预览、展开预览（img_2 / img_11 / img_12）

---

## 一、需求与总体结论

### 1.1 背景

工作台对话过程中，Agent 经常创建或修改图片、HTML、Markdown、PDF、代码文件等资源。目前用户只能：

- 从回答文字里看到路径；
- 或在过程区看到工具调用结果后，再去系统里找文件。

缺少统一的产物收集与内置预览能力，用户无法直接从对话结果中打开资源，也无法在关闭应用后恢复上一次的预览布局。

### 1.2 方案结论

1. **新增内置工具 `preview`**：入参 `List<String> paths`，用于声明本次需要展示给用户的资源；工具只做路径校验与结果登记，不读取内容、不返回文件内容。
2. **Prompt 约束**：用户意图是创建资源时，模型调用 `preview(paths)` 即可，无需把 `preview` 的入参或结果值写进最终回答，正常回答即可。
3. **统一中间件收集**：`DesktopPreviewArtifactMiddleware` 监听工具执行，收集本轮所有 `preview` 目标路径，去重、补全类型元信息。
4. **结束前推送事件**：最终对话结束前，通过现有 `ServiceStreamingMiddleware` 推送新增的 `preview / resource` 事件，携带本次对话涉及的全部资源产物；同时写入会话事件流，支持历史回放与断线重连。
5. **会话预览状态落库**：新增轻量 SQLite 表 `ai_agent_session_preview`，仅保存 `session_id` 与 `preview_content`（包含 `isOpen`、`tabItems` 等预览面板状态），提供 upsert / query 接口。
6. **前端三种展示形态**：
   - AI 消息内产物卡片：位于最终回答之后、复制按钮之前，点击卡片即可预览；
   - 右侧分屏预览（Tab 栏 + 工具栏 + 预览体），支持拖动调整宽度；
   - 展开预览：只铺满左侧栏右侧的聊天区域，不覆盖左侧栏。
7. **初步支持主流资源快捷展示**：HTML（含 Canvas/JS）、Markdown、图片、PDF、文本/代码文件；Office 文档、文件夹与未知类型首期按文件卡片降级提供「系统应用打开」。

### 1.3 非目标（首期不做）

- 不做在线编辑资源并保存回文件；
- 不做多资源并排 diff / 版本对比；
- 不做 Office（docx/xlsx/pptx）内嵌渲染；
- 不做云端产物存储，全部基于本机文件路径；
- 不新增独立 SSE 协议体系，完全复用现有 `StreamEventResponse`。

---

## 二、结合当前项目的现状盘点

### 2.1 后端现有链路

当前桌面端为二段式对话：

```text
POST /api/chat/tasks/submit
  → ChatTaskServiceImpl.submit
    → SessionInitResult 初始化 USER / AI 占位消息
    → AgentRuntimeService.getOrCreate 构建 HarnessAgent
    → executor 启动 Agent
GET /api/chat/tasks/stream?messageId=...&afterSeq=...
  → ReconnectableChatStreamService 轮询 ai_agent_session_message_event
  → SSE 推送 StreamEventResponse
```

关键现有实现：

| 模块 | 文件 | 作用 |
| --- | --- | --- |
| Agent 装配 | `modules/agent/runtime/AgentRuntimeService.java` | 注册附加工具、Prompt、中间件链 |
| 流式事件 | `modules/chat/middleware/ServiceStreamingMiddleware.java` | 将框架回调转换为 `StreamEventResponse` 并写入 Sink |
| 生命周期 | `modules/chat/middleware/SessionLifecycleMiddleware.java` | 收集本轮事件、收口消息与 `events` JSON |
| 事件落库 | `modules/chat/event/store/*`、`modules/chat/event/sink/store/BufferedMessageEventSink.java` | 每个事件按 `event_seq` 写入 `ai_agent_session_message_event` |
| 断线重连 | `modules/chat/service/ReconnectableChatStreamService.java` | 按 `afterSeq` 从事件表回放 |
| 历史回放 | `agentforge-desktop-ui/src/utils/sessionReplay.js` | 将 `messages.events` 还原本地消息结构 |
| 前端事件处理 | `agentforge-desktop-ui/src/pages/workbench/ChatWorkbench.vue#handleEvent` | 处理 `think/resp/tool_call/interrupt/resp_end/error/title` |
| 会话接口 | `modules/session/controller/AgentSessionController.java` | 已有 sessionList/detail/updateContext 等接口 |
| SQLite 迁移 | `sql/sqllite/1.0.x/*.sql` + `DesktopSchemaMigrator` | 启动时按文件名顺序执行增量 SQL |
| 本地资源模型 | `modules/resource/service/DesktopResourceService.java`、前端 `utils/resourceType.js` | 已有图片/PDF/HTML/文档/文件类型判定口径 |

### 2.2 消息事件协议现状

`ServiceStreamingMiddleware.publish(memoryId, event)` 会写入当前会话的 `SessionContext`，最终进入：

- `BufferedMessageEventSink`：持久化到 `ai_agent_session_message_event`，供 SSE 重连和回放；
- `SessionLifecycleMiddleware.collectEvent`：汇总进 `ai_agent_session_message.events`；
- 前端 `streamChatTask`：实时 `onEvent`。

自定义事件可参考会话标题事件：

```java
// AgentStreamEventEnums.EventEnum.SESSION
event.setEvent("session");
event.setType("title");
event.setContent(sessionId);
event.setTitle(title);
event.setIsFinish(false);
```

前端 `ChatWorkbench.handleEvent` 顶部先处理自定义事件，再进入 `switch (event.event)`。

### 2.3 前端现有能力与缺口

已有能力：

- `ChatWorkbench.vue` 已有消息右侧操作、任务计划悬浮面板、底部输入区、消息导航等；
- `MarkdownView.vue` 支持 Markdown 渲染（含代码高亮、KaTeX）；
- `highlight.js` 已在依赖中；
- `electron/main.mjs` 已有 `local-agent:open-path` IPC，可用系统默认程序打开文件或文件夹；
- `electron/preload.cjs` 通过 `contextBridge` 暴露能力；
- 资源类型已在 `resourceType.js` / `DesktopResourceService` 统一为 `image/folder/document/pdf/html/file`。

缺口：

- 没有 `preview` 工具与产物收集事件；
- 没有会话级产物状态；
- 没有内置预览面板与资源内容加载通道；
- 没有预览布局状态持久化（`ai_agent_session_preview`）。

---

## 三、总体架构

### 3.1 端到端链路

```text
① 模型决定展示资源
   ToolExecutionRequest(name=preview, arguments={"paths":["/workspace/xxx.html"]})
        ↓
② DesktopPreviewTool.preview(paths)
   校验路径存在、规范化绝对路径、返回简短成功文本
        ↓
③ DesktopPreviewArtifactMiddleware
   afterToolExecution / afterConcurrentToolExecution 监听 preview
   解析 paths → 去重 → 补全 name/type/previewKind/size → 按 memoryId 暂存
        ↓
④ 对话结束前（onStop / onStopWithError）
   生成 preview 事件：event="preview", type="resource", content=[资源列表]
   streamingMiddleware.publish(memoryId, event)
   sessionLifecycleMiddleware.collectEvent(memoryId, event)
        ↓
⑤ 事件落入 ai_agent_session_message_event + message.events
        ↓
⑥ 前端 ChatWorkbench / sessionReplay 处理 preview 事件
   合并为消息级 message.previewArtifacts 与会话级 previewArtifacts（按 path 去重）
        ↓
⑦ AI 消息内产物卡片展示 → 点击卡片
   → 右侧分屏预览（默认）/ 展开预览
   → 调用 upsert 保存 isOpen + tabItems
        ↓
⑧ 下次进入会话
   query 会话预览状态 + 回放消息事件 → 恢复右侧面板与 Tab
```

### 3.2 数据职责划分

| 数据 | 存储位置 | 说明 |
| --- | --- | --- |
| 本次对话涉及的资源产物列表 | `preview` 事件（消息事件流） | 事实来源；实时 SSE、断线重连、历史回放统一 |
| 预览面板开关 / 打开哪些 Tab / 当前激活 Tab | `ai_agent_session_preview.preview_content` | 纯 UI 布局状态；不重复存文件内容 |
| 资源文件本体 | 本机文件系统 | `preview` 只传路径，不复制、不上传 |

> 这样设计的好处：资源列表与对话消息天然同源、可回放；预览状态表足够简单，只承担「会话级界面状态记忆」。

---

## 四、后端详细设计

### 4.1 新增内置工具 `preview`

建议新增文件：

```text
agentforge-desktop-server/src/main/java/cloud/changlu/agentforge/desktop/modules/preview/tool/DesktopPreviewTool.java
```

工具约定：

- 工具名：`preview`
- 入参：`paths: List<String>`，1~20 个本机绝对路径，**不做工作空间路径限制**
- 返回值：简短文本（如 `Preview registered: 2 resource(s)`），**不返回文件内容**，避免模型把结果复述到回答里
- 校验：
  - 路径非空；
  - 规范化后文件必须存在；
  - 目录暂不进入内嵌预览（可记录后由前端按文件夹类型降级处理，或工具侧直接拒绝，建议记录但标记 `previewKind=folder`）；
  - 路径去重；
  - 允许任意本机绝对路径，不再以会话工作空间作为限制条件。

工具结构示意：

```java
public final class DesktopPreviewTool {

    public static final String TOOL_NAME = "preview";

    @Tool(
            name = TOOL_NAME,
            value = "Declare local resource files that should be shown to the user in the preview panel. "
                    + "Use this for files you created or modified for the user's request. "
                    + "Pass local absolute paths. "
                    + "Do not paste the arguments or return value into the final answer.")
    public String preview(
            @P(
                            name = "paths",
                            description =
                                    "List of 1 to 20 local absolute file paths to preview, for example [\"/workspace/demo.html\"]")
                    List<String> paths) {
        // resolve -> exists -> deduplicate -> normalize -> return simple summary
        return "Preview registered: " + count + " resource(s)";
    }
}
```

### 4.2 Prompt 提示词设计

在 `AgentRuntimeService.build(...)` 的 systemPrompt 组装阶段追加预览约定，建议单独常量维护，例如 `DesktopPreviewPrompt/appender`：

```text
# 资源产物预览（preview）
当用户的问题意图是让你创建、生成或修改可展示的资源文件（如 HTML、Markdown、图片、PDF、代码/文本等）时：
1. 完成文件写入后，调用 preview 工具，paths 传入需要展示给用户的资源路径（支持一次传多个）；
2. 无需将 preview 的入参或结果值放到最终回答中，正常回答即可；
3. 不要在回答中堆积大段文件路径或工具返回值，用户会从消息内产物卡片和右侧预览面板查看；
4. 仅对确实需要向用户展示的最终资源调用 preview，不要对临时中间文件或无关文件调用；
5. 简单知识问答、无需产物的任务不要调用 preview。
```

Prompt 需要与工具同源接入，首期默认开启；后续如需开关可复用 Agent 配置的 `experConfig`。

### 4.3 统一中间件收集与结束前推送

建议新增文件：

```text
agentforge-desktop-server/src/main/java/cloud/changlu/agentforge/desktop/modules/preview/middleware/DesktopPreviewArtifactMiddleware.java
```

职责：

1. 监听 `afterToolExecution` 与 `onConcurrentToolExecutionComplete`（并发工具场景）；
2. 识别 `toolRequest.name()` 为 `preview`；
3. 解析 `toolRequest.arguments()` 中的 `paths`（JSON 字符串或对象）；
4. 规范路径、去重、生成产物元信息，按 `memoryId`（即 sessionId）暂存；
5. 在最终收口 `onStop` / `onStopWithError` 时，把本轮收集到的产物通过预览事件推送，并清理内存状态；
6. HITL 等待（`interrupt`）期间不提前推送、不清理状态，恢复后继续累积，最终结束时统一推送一次。

产物元信息结构：

```json
{
  "index": 0,
  "name": "带你去看海.html",
  "path": "/Users/me/workspace/带你去看海.html",
  "type": "html",
  "fileType": "html",
  "size": 18342,
  "previewKind": "html"
}
```

字段说明：

| 字段 | 说明 |
| --- | --- |
| `index` | 本轮事件内顺序号，从 0 开始 |
| `name` | 文件名 |
| `path` | 规范化后的绝对路径（前端与协议加载主键） |
| `type` | 与现有 `DesktopResourceService` 一致：`html/image/pdf/document/file/folder` |
| `fileType` | 小写扩展名，例如 `html/md/png/pdf/js` |
| `size` | 文件字节数，不存在或失败时为 0 |
| `previewKind` | 前端渲染器路由键：`html/markdown/image/pdf/text/code/office/folder/unknown` |

中间件与事件推送的约定：

- 中间件注册位置放在 `TodoPlanMiddleware` 之后、`ServiceStreamingMiddleware` 之前，保证 `onStop` 时先发 `preview` 事件，再由流式中间件发送 `resp_end`；
- 推送时同时调用：

```java
streamingMiddleware.publish(memoryId, previewEvent);
sessionLifecycleMiddleware.collectEvent(memoryId, previewEvent);
```

  `publish` 负责实时 SSE 与事件表落库；`collectEvent` 保证最终 `ai_agent_session_message.events` 快照中也包含 `preview` 事件，历史回放无需扫描事件表。
- 本轮没有任何 `preview` 调用时不发送事件，保持旧会话行为完全一致；
- 同一路径多次 `preview` 只保留一次，顺序按首次声明顺序；
- 工具执行失败（`preview` 本身失败）不加入产物列表。

### 4.4 新增 `preview` SSE 事件协议

在 `AgentStreamEventEnums` 扩展：

```java
public enum EventEnum {
    SESSION("session", "会话事件", TypeEnum.TITLE),
    PREVIEW("preview", "资源产物事件", TypeEnum.RESOURCE);
    // ...
}

public enum TypeEnum {
    TITLE("title", "会话标题更新"),
    RESOURCE("resource", "会话资源产物列表");
    // ...
}
```

新增处理器：

```text
agentforge-desktop-server/src/main/java/cloud/changlu/agentforge/desktop/modules/agent/protocal/processor/AgentPreviewProcessor.java
```

事件结构：

```json
{
  "event": "preview",
  "type": "resource",
  "isFinish": true,
  "eventSeq": 42,
  "content": [
    {
      "index": 0,
      "name": "带你去看海.html",
      "path": "/Users/me/workspace/带你去看海.html",
      "type": "html",
      "fileType": "html",
      "size": 18342,
      "previewKind": "html"
    }
  ]
}
```

说明：

- 复用现有 `StreamEventResponse`，不新增字段；
- `content` 直接承载资源数组；`BufferedMessageEventSink` 仅合并字符串增量事件，不会误合并该事件；
- 事件在对话结束前发送一次，实时订阅端收到后即可刷新 AI 消息内产物卡片；历史回放从 `message.events` 中解析；
- 断线重连后 `afterSeq` 回放会重新收到该事件，前端按 `path` 去重，保证幂等。

### 4.5 会话预览状态表与接口

#### 表结构

新增迁移脚本：

```text
agentforge-desktop-server/sql/sqllite/1.0.x/20261215010000_desktop_session_preview.sql
```

沿用项目基线约定「业务表只保留 id 主键，不创建二级索引 / 唯一索引」：

```sql
-- 2026.12.15：会话级资源产物预览面板状态
CREATE TABLE IF NOT EXISTS ai_agent_session_preview (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    session_id      TEXT NOT NULL,
    preview_content TEXT NOT NULL DEFAULT '{}',
    create_time     TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    modify_time     TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
```

`preview_content` 初始结构沿用前端约定：

```json
{
  "isOpen": true,
  "tabItems": [
    {
      "index": 0,
      "name": "带你去看海.html",
      "path": "/Users/me/workspace/带你去看海.html",
      "isActive": true
    }
  ]
}
```

约定：

- `isOpen`：右侧预览面板是否打开（全屏态也可由前端独立维护，是否落入该字段见 §5.5）；
- `tabItems`：当前打开的预览 Tab；`index` 为 Tab 顺序，`isActive` 标记当前激活 Tab；
- 资源本体元信息仍以 `preview` 事件为准，表中只存面板状态，避免两份数据不一致；
- 首次查询无记录时返回默认值 `{ "isOpen": false, "tabItems": [] }`；
- 同一会话只保留一行：由于基线不建唯一索引，由 Service 层串行「先查后更新/插入」，单用户桌面端可接受；如后续多端并发可再补唯一索引与冲突处理。

#### 后端分层

| 文件 | 职责 |
| --- | --- |
| `modules/preview/domain/SessionPreviewPojo.java` | `id/sessionId/previewContent/createTime/modifyTime` |
| `modules/preview/dao/SessionPreviewMapper.java` | MyBatis 注解：`selectBySessionId`、`insert`、`updateContentById` |
| `modules/preview/service/SessionPreviewService.java` | `query(sessionId)`、`upsert(sessionId, previewContent)`，JSON 校验、时间维护 |
| `modules/preview/controller/AgentSessionPreviewController.java` | 对外 HTTP 接口 |

#### 接口设计

沿用现有风格：`POST` + JSON，路径挂在 `/api/agent/sessions/preview` 下。

1）查询会话预览状态：

```text
POST /api/agent/sessions/preview/query
Content-Type: application/json

{
  "sessionId": "3f6c..."
}
```

返回：

```json
{
  "sessionId": "3f6c...",
  "previewContent": {
    "isOpen": true,
    "tabItems": [
      {
        "index": 0,
        "name": "带你去看海.html",
        "path": "/Users/me/workspace/带你去看海.html",
        "isActive": true
      }
    ]
  }
}
```

2）保存会话预览状态：

```text
POST /api/agent/sessions/preview/upsert
Content-Type: application/json

{
  "sessionId": "3f6c...",
  "previewContent": {
    "isOpen": true,
    "tabItems": [
      {
        "index": 0,
        "name": "带你去看海.html",
        "path": "/Users/me/workspace/带你去看海.html",
        "isActive": true
      }
    ]
  }
}
```

返回：`true`。

校验与兜底：

- `sessionId` 必填，且会话存在（可复用 `AgentSessionService` 校验逻辑）；
- `previewContent` 非对象时拒绝；`tabItems` 非数组时规范化为空数组；`isOpen` 转布尔；
- 单会话 Tab 数量上限建议 20，超出截断；
- 会话删除时可忽略清理或同步删除预览行（首期逻辑删除会话，预览行残留无影响）。

---

## 五、前端详细设计

### 5.1 资源菜单与事件归并

#### API 封装

新增：

```text
agentforge-desktop-ui/src/api/preview.js
```

方法：

```js
export function querySessionPreview(sessionId)
export function upsertSessionPreview(sessionId, previewContent)
```

#### 事件 reducer

新增：

```text
agentforge-desktop-ui/src/utils/previewEventReducer.js
```

职责：

- 识别 `event.event === 'preview' && event.type === 'resource'`；
- 解析 `event.content` 数组，按 `path` 去重，补齐默认 `previewKind`；
- 合并到会话级 `previewArtifacts`；
- 会话回放 `sessionReplay.js` 同步处理 `case 'preview'`，将产物挂到消息或汇总结果中；
- 与实时事件路径保持同一套解析逻辑，保证实时与回放一致。

#### 预览类型路由

新增：

```text
agentforge-desktop-ui/src/utils/previewKind.js
```

按 `type/fileType` 判定 `previewKind`，与后端保持同一口径：

| 扩展名 / 类型 | previewKind | 首期渲染方式 |
| --- | --- | --- |
| `html / htm`，`type=html` | `html` | iframe 内嵌预览（支持脚本/Canvas/CSS/相对资源） |
| `md / markdown` | `markdown` | 复用 `MarkdownView` 渲染 |
| `png/jpg/jpeg/gif/webp/bmp/svg`，`type=image` | `image` | `<img>` 展示，支持缩放/适应 |
| `pdf`，`type=pdf` | `pdf` | 内嵌 PDF 查看器 / iframe |
| `txt/json/yaml/yml/xml/csv/log/java/js/ts/tsx/jsx/vue/py/go/rs/sh/sql/css/scss/html 等文本代码` | `text` / `code` | `fetch` 文本内容 + `<pre>`（`highlight.js` 高亮） |
| `doc/docx/xls/xlsx/ppt/pptx` | `office` | 降级卡片：图标 + 文件信息 + 「使用系统应用打开」 |
| 文件夹 `folder` | `folder` | 降级卡片：目录信息 + 「打开文件夹」 |
| 其他 | `unknown` | 降级卡片 + 「使用系统应用打开」 |

> 首期快捷展示重点覆盖：HTML、Markdown、图片、PDF、文本/代码。

### 5.2 资源内容加载通道（Electron 自定义协议）

当前渲染进程不能直接把任意本机绝对路径作为 `img/iframe` 的 URL（开发态为 `http://127.0.0.1:1420`，且开启了 `webSecurity: true`）。建议在 Electron 主进程注册只读自定义协议：

```text
agentforge-preview://local/<encodeURIComponent(absPath)>?v=<mtime>
```

实现要点（`electron/main.mjs`）：

- 启动早期调用 `protocol.registerSchemesAsPrivileged([{ scheme: 'agentforge-preview', privileges: { standard: true, secure: true, supportFetchAPI: true, corsEnabled: true } }])`；
- `app.whenReady()` 后 `protocol.handle('agentforge-preview', request => ...)`：
  - 解析 URL 得到本地路径；
  - 仅允许文件读取，目录返回 404/错误；
  - 按扩展名返回正确 `Content-Type`（html、js、css、png、svg、pdf、md、json 等）；
  - 使用 `net.fetch(pathToFileURL(filePath).toString())` 或 `fs.createReadStream` 返回响应；
- 前端统一通过工具函数拼接 URL：`buildPreviewUrl(path)`；
- HTML 内相对路径（`./style.css`、`./main.js`、图片）通过协议路径自动解析到同目录，满足 Canvas/复杂静态页面预览；
- 访问安全：iframe 使用 `sandbox="allow-scripts allow-forms allow-modals allow-downloads"`，**不开启 `allow-same-origin`**，避免预览页面访问父窗口与 Electron API；协议层不暴露写能力。

> 浏览器直开调试环境（无 `window.electronAPI`）可降级为系统打开或提示仅在桌面端可内嵌预览。

### 5.3 组件拆分

建议新增组件：

```text
agentforge-desktop-ui/src/components/preview/PreviewArtifactsBar.vue     # 消息内产物卡片收集展示
agentforge-desktop-ui/src/components/preview/PreviewFileIcon.vue          # 纯 SVG 文件格式图标
agentforge-desktop-ui/src/components/preview/PreviewPanel.vue            # 右侧分屏 / 展开共享面板
agentforge-desktop-ui/src/components/preview/PreviewTabBar.vue           # 顶部 Tab 栏 + 右上角展开/收拢控制
agentforge-desktop-ui/src/components/preview/PreviewToolbar.vue          # 文件名 / 缩放 / 更多操作
agentforge-desktop-ui/src/components/preview/PreviewViewer.vue           # 按 previewKind 分发
agentforge-desktop-ui/src/components/preview/viewers/HtmlPreview.vue
agentforge-desktop-ui/src/components/preview/viewers/MarkdownPreview.vue
agentforge-desktop-ui/src/components/preview/viewers/ImagePreview.vue
agentforge-desktop-ui/src/components/preview/viewers/PdfPreview.vue
agentforge-desktop-ui/src/components/preview/viewers/CodePreview.vue
agentforge-desktop-ui/src/components/preview/viewers/UnsupportedPreview.vue
```

### 5.4 消息内产物卡片收集展示（最终落地形态）

展示位置：**AI 最终回答之后、复制/更多消息操作按钮之前**，按消息维度聚合展示，而不是固定在对话区底部或输入框上方。

数据来源：

- 实时对话：`handleEvent` 收到 `preview / resource` 事件后，同时写入会话级 `previewArtifacts` 与当前 AI 消息的 `message.previewArtifacts`；
- 历史回放：`sessionReplay` 解析 `preview` 事件时写入对应消息的 `previewArtifacts`；
- 每条消息只展示自己这一轮涉及的产物，避免不同轮次产物混在同一个区域。

卡片布局：

- 使用 `display: flex; flex-flow: row wrap;`，一行可展示多个产物；
- 单卡宽度限制约 220~320px，**不拉伸占满整行**；
- 左侧为纯 SVG 文件格式图标（不显示扩展名文字）；
- 中部为文件名 + 文件类型/大小；
- 右侧仅保留「…」更多菜单，包含：
  - 使用系统应用打开；
  - 打开所在文件夹；
  - 复制完整路径。

交互约定：

- **点击卡片主体即可在右侧打开预览并激活对应 Tab**；
- 卡片上不再提供「打开」按钮；
- 「…」菜单中不再重复提供「右侧预览」「全屏预览」，避免与卡片点击、预览面板右上角控制重复；
- 同一路径在消息内去重；新产物到达时追加并保持声明顺序；
- 无产物时不渲染卡片区域，消息布局与普通对话一致。

### 5.5 右侧预览布局、展开与拖拽

在 `ChatWorkbench.vue` 中维护会话级预览状态：

```js
previewArtifacts: [],        // 来自 preview 事件，会话内去重
previewState: {              // 与后端 preview_content 同构
  isOpen: false,
  tabItems: []
},
previewFullscreen: false,    // 面板展开态（仅覆盖聊天区）
previewPanelWidth: 0         // 用户拖动后的预览宽度，0 表示使用默认宽度
```

布局结构：

```text
.chat-main（横向 Flex）
├─ .chat-column（左侧聊天列）
│  ├─ .chat-header（标题 / 交互模式 / 任务看板 / 预览切换）
│  └─ .chat-stage-row（对话、输入框、任务计划悬浮面板）
└─ .desktop-preview-panel（右侧预览，全高）
   ├─ PreviewTabBar（顶部 Tab + 右上角展开/收拢控制）
   ├─ PreviewToolbar（文件名、缩放、更多操作）
   └─ PreviewViewer（资源预览内容）
```

顶部与分隔线：

- Tab 栏位于预览面板最顶部，高度 56px，与左侧 `.chat-header` 高度一致；
- Tab 栏底部分隔线与左侧聊天头部横线保持同一条水平线；
- 文件名工具栏下方不再额外画横线，减少视觉分割线数量；
- 右上角控制全部使用自定义 SVG：
  - 分屏态：面板图标表示收拢；
  - 展开态：面板 + 向右箭头表示收拢回右侧；
  - 展开/退出展开：四角扩展/回收图标，并在展开态显示激活底色。

展开（全屏）行为：

- 展开按钮只把预览面板铺满**左侧栏右侧的聊天区域**，不覆盖左侧会话栏，也不是整窗 `fixed` 浮层；
- 收起展开后恢复之前的右侧分屏宽度与 Tab 状态；
- 展开态下隐藏拖拽手柄，避免误操作。

拖拽调整宽度：

- 预览面板左侧提供拖拽分隔条，鼠标变为 `col-resize`；
- 最小宽度 320px，最大宽度约为聊天区域总宽的 78%，并限制不超过 1200px；
- 拖拽时给面板加 `is-resizing`，临时屏蔽 iframe 指针事件，避免拖动中断；
- 宽度写入 `localStorage`（`agentforge.preview.panelWidth`），下次打开沿用。

顶部入口：

- 聊天头部右上角顺序调整为：交互模式下拉 → 任务看板 → 预览切换；
- 预览切换按钮位于任务看板右侧，有产物时可展开/收拢预览，无产物时置灰；
- 预览面板展开时按钮高亮。

Tab 管理规则：

- 点击消息内产物卡片时：
  - 若路径已在 `tabItems` 中：切换 `isActive=true` 并打开面板；
  - 若不存在：追加 `{ index: nextIndex, name, path, isActive: true }`，其他 Tab 置 `isActive=false`；
- 关闭 Tab：移除该项；若关闭的是激活项，激活相邻 Tab；
- 切换 Tab：更新 `isActive`；
- 每次 `isOpen` / `tabItems` / 激活项变化触发持久化（防抖 250ms）。

会话切换与恢复流程：

```text
openSession / loadMessages
  ├─ 读取历史消息 → replay preview 事件 → message.previewArtifacts
  ├─ querySessionPreview(sessionId)
  │    → 恢复 previewState（isOpen / tabItems）
  │    → 过滤不存在/已失效的 path（或显示失效态）
  └─ 若 isOpen=true 且存在有效 Tab → 自动展示右侧预览面板
新建会话 / 切换会话前
  ├─ flush 未保存的 upsert 与宽度
  └─ 重置 previewArtifacts / previewState / previewFullscreen
```

### 5.6 与现有模式的兼容

- 发布模式（elegant）：
  - 过程区过滤 `toolName === 'preview'` 的工具卡片（与 `todoplan` 一致）；
  - 用户通过消息内产物卡片和右侧预览面板感知资源；
  - 保留最终回答正常展示。
- 调试模式（debug）：
  - 仍展示原始 `preview` 工具卡片（入参 `paths` 与简短返回），方便排查。
- 任务计划悬浮面板与本预览面板的共存：
  - 预览面板作为 `.chat-main` 的第二个列，独立占据聊天区右侧；
  - 任务计划悬浮面板仍位于左侧聊天列内，不再需要根据预览宽度做 `right` 偏移；
  - 预览面板展开时覆盖聊天列区域，计划悬浮面板随之被覆盖，不产生层级冲突。

---

## 六、文件改动清单

### 6.1 后端（新增 / 修改）

```text
# SQL
agentforge-desktop-server/sql/sqllite/1.0.x/20261215010000_desktop_session_preview.sql   # 新增

# Preview 模块
agentforge-desktop-server/src/main/java/cloud/changlu/agentforge/desktop/modules/preview/tool/DesktopPreviewTool.java
agentforge-desktop-server/src/main/java/cloud/changlu/agentforge/desktop/modules/preview/middleware/DesktopPreviewArtifactMiddleware.java
agentforge-desktop-server/src/main/java/cloud/changlu/agentforge/desktop/modules/preview/domain/SessionPreviewPojo.java
agentforge-desktop-server/src/main/java/cloud/changlu/agentforge/desktop/modules/preview/domain/req/SessionPreviewQueryReq.java
agentforge-desktop-server/src/main/java/cloud/changlu/agentforge/desktop/modules/preview/domain/req/SessionPreviewUpsertReq.java
agentforge-desktop-server/src/main/java/cloud/changlu/agentforge/desktop/modules/preview/domain/vo/SessionPreviewVo.java
agentforge-desktop-server/src/main/java/cloud/changlu/agentforge/desktop/modules/preview/dao/SessionPreviewMapper.java
agentforge-desktop-server/src/main/java/cloud/changlu/agentforge/desktop/modules/preview/service/SessionPreviewService.java
agentforge-desktop-server/src/main/java/cloud/changlu/agentforge/desktop/modules/preview/controller/AgentSessionPreviewController.java

# 事件协议与装配
modules/agent/protocal/enums/AgentStreamEventEnums.java         # 新增 PREVIEW / RESOURCE
modules/agent/protocal/processor/AgentPreviewProcessor.java     # 新增
modules/agent/runtime/AgentRuntimeService.java                  # 注册工具、Prompt、Middlewares
```

### 6.2 前端（新增 / 修改）

```text
agentforge-desktop-ui/src/api/preview.js                                # 新增
agentforge-desktop-ui/src/utils/previewEventReducer.js                  # 新增
agentforge-desktop-ui/src/utils/previewKind.js                          # 新增
agentforge-desktop-ui/src/components/preview/PreviewArtifactsBar.vue    # 消息内产物卡片
agentforge-desktop-ui/src/components/preview/PreviewFileIcon.vue        # 纯 SVG 文件格式图标
agentforge-desktop-ui/src/components/preview/PreviewPanel.vue           # 右侧预览 / 拖拽 / 展开
agentforge-desktop-ui/src/components/preview/PreviewTabBar.vue          # 顶部 Tab 与右上角控制
agentforge-desktop-ui/src/components/preview/PreviewToolbar.vue         # 缩放与更多操作
agentforge-desktop-ui/src/components/preview/PreviewViewer.vue          # 预览分发
agentforge-desktop-ui/src/components/preview/viewers/*                  # 各格式 Viewer
agentforge-desktop-ui/src/pages/workbench/ChatWorkbench.vue             # 预览状态、顶部入口、布局与持久化
agentforge-desktop-ui/src/utils/sessionReplay.js                        # 回放 preview 事件
agentforge-desktop-ui/src/modes/elegant/ElegantMessage.vue              # 发布模式过滤 preview 工具卡片
agentforge-desktop-ui/electron/main.mjs                                 # 注册 agentforge-preview 协议
agentforge-desktop-ui/src/styles/chat.css                               # 预览布局、顶部入口、左侧对齐样式
agentforge-desktop-ui/tests/preview-utils.test.mjs                      # 预览工具函数测试
```

---

## 七、边界情况与风险控制

| 场景 | 处理策略 |
| --- | --- |
| 模型未调用 `preview` | 不产生 `preview` 事件，不显示消息内产物卡片，行为与现在一致 |
| 模型多次调用 `preview` | 中间件按 `path` 去重、保留首次顺序，结束时合并为一个事件推送一次 |
| `preview` 入参非法 / 文件不存在 | 工具拒绝并返回错误提示；中间件不收集；不影响正常回答 |
| 路径为相对路径 | 以当前运行的工作空间 root 解析为绝对路径后再存储 |
| 并发工具调用同时 `preview` | 中间件同时监听 `afterConcurrentToolExecutionComplete` 收集，按到达顺序合并 |
| HITL 中断暂停再恢复 | 中间件按 `memoryId` 保留收集结果，仅最终结束前推送一次 |
| 用户中途停止 / 流异常 | `onStopWithError` / 取消收口时已收集产物仍尝试推送一次；若为空则不发 |
| 断线重连 | `preview` 事件已落入 `ai_agent_session_message_event`，按 `afterSeq` 重放；前端按 `path` 幂等去重 |
| 历史会话回放 | `message.events` 中包含 `preview` 事件，`sessionReplay` 还原为 artifacts |
| 文件被删除/移动 | 预览时协议返回失败或前端检测失效，卡片显示不可用并提供「在系统打开」/刷新 |
| 大文件/二进制 | 事件只传元信息；文本预览限制读取大小（建议 2MB 上限，超出显示「使用系统打开」）；图片/PDF 流式加载 |
| HTML 安全 | iframe `sandbox` 禁用同源；协议只读；不开启 Node 集成 |
| 会话切换 / 新建 | 先 flush 旧会话 upsert，再重置前端状态；查询新会话 `preview_content` |
| 会话分支 / 删除 | 首期分支不继承预览面板状态，打开新会话重新查询默认值；删除会话不影响历史文件 |
| 预览状态表并发写 | 单用户桌面端串行 upsert；防抖保存；后续如需并发可加唯一索引 |

---

## 八、实施拆分建议

### 第一阶段：后端能力打通（1 天）

1. 新增迁移 SQL 与 `SessionPreview` 的 mapper/service/controller；
2. 新增 `DesktopPreviewTool`，注册到 `AgentRuntimeService`，追加 Prompt；
3. 扩展事件枚举与 `AgentPreviewProcessor`；
4. 实现 `DesktopPreviewArtifactMiddleware`，接入中间件链并验证事件落库；
5. 后端测试：工具校验、中间件收集去重、事件顺序、表 upsert/query。

### 第二阶段：前端预览 MVP（1.5 天）

1. Electron 注册 `agentforge-preview://` 协议与 `buildPreviewUrl`；
2. 新增 `previewEventReducer`、`sessionReplay` 支持、`ChatWorkbench` 事件处理；
3. 实现 `PreviewArtifactsBar` 消息内产物卡片展示；
4. 实现 `PreviewPanel` 右侧分屏 + Tab 栏 + 工具栏；
5. 首期 Viewer：HTML、Markdown、图片、文本/代码；
6. 接入 `querySessionPreview` / `upsertSessionPreview`，实现打开状态与 Tab 恢复。

### 第三阶段：全屏与完善（0.5~1 天）

1. 展开预览与退出恢复；
2. PDF 内嵌预览；
3. Office / 文件夹 / 未知类型降级卡片与系统打开；
4. 缩放控制、加载失败态、文件失效态；
5. 发布模式过程区过滤 `preview` 工具卡片；
6. 与任务计划悬浮卡片并存避让；
7. 联调测试与边界用例验证。

---

## 九、测试与验收方案

### 9.1 后端验证

- `preview` 工具：
  - 合法文件路径返回简短成功文本；
  - 不存在路径/空列表/非法参数返回校验错误；
  - 相对路径按工作空间 root 解析正确。
- 中间件：
  - 顺序多次 `preview` 去重并保持首次顺序；
  - 并发工具调用正确收集；
  - 无 `preview` 调用时不产生事件；
  - 仅在结束前发送一次事件；
  - `onStopWithError` 场景安全兜底。
- 事件：
  - SSE 中 `preview` 事件出现在 `resp_end` 之前；
  - `ai_agent_session_message_event` 与 `message.events` 均能回放该事件。
- 会话预览状态：
  - query 无记录返回 `{isOpen:false, tabItems:[]}`；
  - upsert 后 query 返回一致 JSON；
  - 同会话多次 upsert 只保留一行；
  - 非法 `previewContent` 兜底规范化。

### 9.2 前端验证

- 收到 `preview` 事件后 AI 消息内展示产物卡片；
- 点击卡片右侧预览面板展示资源，Tab 状态正确；
- 切换 Tab / 关闭 Tab / 关闭面板后刷新或重进会话，状态恢复；
- 展开预览可进入、退出并回到分屏态；
- HTML 内嵌页面可运行 JS/Canvas 并加载相对 CSS/JS/图片；
- Markdown/图片/PDF/代码文本分别正确渲染；
- 不支持类型显示降级卡片并可调用系统应用打开；
- 调试模式仍能看到 `preview` 工具卡片，发布模式过程区不展示；
- 无产物会话布局与现有行为完全一致。

### 9.3 手工测试 Prompt

```text
请用纯 HTML + Canvas 代码帮我做一个交互页面，保存为当前工作空间下的「带你去看海.html」。
页面要求：
- 五层起伏的波浪、太阳光晕、飘动云朵；
- 点击画面可以在白天 → 黄昏 → 夜晚之间切换；
- 纯 Canvas 手写，无任何外部依赖。
完成后调用 preview 工具展示这个文件给我，回答里简单说明即可，不要把 preview 的参数或结果放到回答中。
```

预期：

1. 对话结束后当前 AI 消息内出现「带你去看海.html」产物卡片；
2. 点击卡片右侧出现预览面板，页面可交互运行；
3. 可切换展开预览与缩放，更多菜单可用系统默认浏览器打开文件；
4. 关闭应用重新进入该会话，预览面板打开状态与 Tab 恢复；
5. 在调试模式可看到 `preview` 工具卡片及其入参/返回。

多产物测试 Prompt：

```text
请在当前工作空间生成以下三个文件并调用 preview 一次全部展示：
1. demo.html（简单好看的渐变卡片页面）
2. note.md（记录 demo.html 的说明）
3. chart.png（用脚本生成的简单图片）
最后用一两句话总结即可，不要输出 preview 入参和结果。
```

预期当前 AI 消息内出现三张产物卡片，点击卡片可打开右侧多个 Tab 并切换。

---

## 十、验收标准

1. 多步骤/资源生成任务完成后，模型按 Prompt 调用 `preview`，最终回答不包含 `preview` 入参与结果值；
2. 后端在对话结束前推送一次 `preview / resource` 事件，内容包含本次涉及资源列表且已去重；
3. 前端在 AI 消息内展示产物卡片，点击卡片可打开右侧预览面板，面板可展开/收拢/拖动调整宽度；
4. 支持 HTML、Markdown、图片、PDF、文本/代码首期主流资源展示；其他类型可降级并调用系统应用打开；
5. `ai_agent_session_preview` 正确保存与查询 `isOpen` 和 `tabItems`，重新进入会话可恢复；
6. 实时对话、断线重连、历史回放三种路径获取到的资源产物一致；
7. 未调用 `preview` 的会话无任何新增 UI 与行为变化。

---

## 十一、前端当前支持的预览文件格式

前端以 `previewKind` 作为渲染路由键，类型判定同时参考后端事件中的 `type/fileType` 与扩展名；文件卡片左侧使用纯 SVG 格式图标（不使用文字）。

| 文件格式 / 扩展名 | previewKind | 当前渲染方式 | 支持状态 |
| --- | --- | --- | --- |
| `.html` / `.htm` | `html` | `HtmlPreview`：iframe 内嵌，通过 `agentforge-preview://` 协议加载，支持脚本、Canvas、CSS 与相对资源 | 已支持 |
| `.md` / `.markdown` | `markdown` | `MarkdownPreview`：读取文本后复用 `MarkdownView` 渲染 | 已支持 |
| `.png` / `.jpg` / `.jpeg` / `.gif` / `.webp` / `.bmp` / `.svg` | `image` | `ImagePreview`：`<img>` 展示，支持缩放、适应窗口 | 已支持 |
| `.pdf` | `pdf` | `PdfPreview`：内嵌 PDF 查看器（iframe） | 已支持 |
| `.txt` / `.log` / `.csv` | `text` | `CodePreview`：纯文本展示 | 已支持 |
| `.json` / `.yaml` / `.yml` / `.xml` / `.java` / `.js` / `.ts` / `.tsx` / `.jsx` / `.vue` / `.py` / `.go` / `.rs` / `.sh` / `.sql` / `.css` / `.scss` | `code` | `CodePreview`：受控读取文本，使用 `highlight.js` 高亮；超过 2MB 降级为系统打开 | 已支持 |
| `.doc` / `.docx` | `office` | `UnsupportedPreview`：文件信息卡片 + 使用系统应用打开 | 已降级支持 |
| `.xls` / `.xlsx` | `office` | 同上，卡片图标使用表格网格 SVG | 已降级支持 |
| `.ppt` / `.pptx` | `office` | 同上，卡片图标使用图表 SVG | 已降级支持 |
| 文件夹 | `folder` | `UnsupportedPreview`：打开文件夹 | 已降级支持 |
| 其他未知类型 | `unknown` | `UnsupportedPreview`：文件信息 + 使用系统应用打开 | 已降级支持 |

文件格式 SVG 图标约定：

| 类型 | 图标元素 |
| --- | --- |
| HTML | 文件轮廓 + `</>` 代码符号 |
| Markdown | 文件轮廓 + 文本线条与向下箭头 |
| 图片 | 文件轮廓 + 山形与太阳 |
| PDF | 文件轮廓 + 文本线条与书签 |
| Word / Excel / PowerPoint | 文件轮廓 + 文档线条 / 表格网格 / 柱状图 |
| 代码 | 文件轮廓 + 大括号 |
| 文本 | 文件轮廓 + 文本行 |
| 文件夹 | 文件夹轮廓与分隔线 |
| 未知 | 文件轮廓 + 省略点 |

内容加载与限制：

- 二进制资源（图片、PDF）与 HTML 通过 Electron 自定义协议 `agentforge-preview://local/...` 读取；
- 文本/代码/Markdown 通过该协议 `fetch` 后在前端渲染；
- 文本/代码预览设置 2MB 上限，超出时提示使用系统应用打开；
- HTML 使用 iframe `sandbox="allow-scripts allow-forms allow-modals allow-downloads"`，不开放 `allow-same-origin`；
- 协议响应补充 `Access-Control-Allow-Origin: *`，支持渲染进程文本读取；
- 文件不存在或读取失败时，界面展示加载失败态，不阻塞对话主流程。

---

## 十二、本地优化与后续调整记录

以下为方案落地后在本地实际调整过的点，已反映在上文最终设计中：

| 序号 | 调整点 | 最终结果 |
| --- | --- | --- |
| 1 | `preview` 工具路径限制 | 去掉 `workspaceRoot` 构造参数，工具无参创建；允许任意本机绝对路径，不再限制在会话工作空间内 |
| 2 | 产物展示位置 | 从对话底部独立产物栏改为**AI 消息内部、复制按钮之前**，按消息绑定 `previewArtifacts` |
| 3 | 卡片排列 | 从纵向单列改为横向自动换行，一行可展示多个产物；单卡宽度 220~320px，不拉伸占满整行 |
| 4 | 卡片点击 | 点击卡片主体即可打开右侧预览；移除卡片上的「打开」按钮 |
| 5 | 卡片更多菜单 | 移除「右侧预览」「全屏预览」菜单项，只保留系统打开、打开文件夹、复制路径 |
| 6 | 文件格式图标 | 从扩展名文字徽标改为纯 SVG 格式图标，按 HTML/Markdown/图片/PDF/Office/代码/文本/文件夹/未知分类绘制 |
| 7 | 右侧预览布局 | 从右上角悬浮卡片演进为与聊天列并列的全高预览面板；Tab 固定在面板顶部 |
| 8 | 顶部对齐与分隔线 | Tab 栏高度对齐左侧聊天头部（56px），保留一条对齐的分隔线；移除文件名工具栏下方多余横线 |
| 9 | 右上角控制 | 使用自定义 SVG 的展开/退出展开、收拢图标；展开态显示激活底色，展开后收拢图标切换为面板 + 向右箭头 |
| 10 | 展开范围 | 展开只铺满左侧会话栏右侧的聊天区域，不覆盖左侧栏、也不再使用整窗 fixed 浮层 |
| 11 | 宽度拖拽 | 预览面板左侧新增拖拽分隔条，最小 320px，最大约 78% / 1200px；宽度写入 `localStorage` |
| 12 | 顶部预览入口 | 工具栏顺序调整为「交互模式 → 任务看板 → 预览切换」；预览按钮位于任务看板右侧，可展开/收拢，展开时高亮 |
| 13 | 会话状态恢复 | `isOpen` / `tabItems` 通过 `ai_agent_session_preview` 持久化；预览面板宽度单独本地记忆 |

---

整理者：长路　创建时间：2026.12.15　更新时间：2026.12.16
