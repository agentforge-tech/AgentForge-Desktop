# AgentHub Desktop 平台资源工具映射

> 日期：2026-12-18
>
> 范围：本地工作台绑定平台资源后，平台资源 Tool 在 Agent 工具行中的展示名称与图标映射
>
> 目标：让用户在 Agent 执行过程中能看懂"正在调用哪个平台资源能力"，而不是看到底层技术工具名

---

## 1. 背景

本地工作台绑定平台资源（知识库、HTTP 插件、MCP、关联 Agent）后，会在构建 Agent 时把这些能力注册为 Tool：

- 知识库 / 关联 Agent：注解式 Tool，名称编译期固定；
- HTTP 插件 / MCP：由平台 `/open/v1/desktop/resources/tools/describe` 动态下发描述，名称按资源动态生成。

平台资源 Tool 的技术名称带有 `platform_` 前缀用于与本地 Tool 隔离，但直接展示给用户可读性差。因此统一在 `toolMeta.js` 中补齐展示名称与图标，工具行优先展示业务语义名称。

---

## 2. 平台资源工具清单

| 资源类型 | 工具名规则 | 来源 | 说明 |
| --- | --- | --- | --- |
| 知识库 | `platform_knowledge_search` | `PlatformKnowledgeTool`（注解） | 检索当前 Agent 已绑定的知识库 |
| 关联 Agent | `platform_agent_detail` | `PlatformRelatedAgentTool`（注解） | 查看关联 Agent 详情 |
| 关联 Agent | `platform_agent_talk` | `PlatformRelatedAgentTool`（注解） | 把问题转交关联 Agent，支持 sessionId 多轮追问 |
| HTTP 插件 | `platform_plugin_{methodName}` | 平台 `tools/describe` 下发 | 每个插件方法一个 Tool，`methodName` 取自插件方法 |
| MCP | `platform_mcp_{pluginId}_{serverName}__{toolName}` | 平台 `tools/describe` 下发 | 与平台 `McpToolFactory` 的 `alias__toolName` 规则一致 |

补充：

- `methodName` / MCP `toolName` 在编译期未知，桌面端不做重命名，直接使用平台下发的 `ToolDescriptor.toolName`。
- `serverName` 按平台规则归一化：非 `[a-zA-Z0-9_-]` 字符替换为 `_`。

---

## 3. 展示名称与图标映射

映射集中在 `agentforge-desktop-ui/src/constants/toolMeta.js`，同时导出 `label`（展示名称）和 `iconKey`（图标标识）。

| 工具名 | 展示名称 | 图标标识 | 图标说明 |
| --- | --- | --- | --- |
| `platform_knowledge_search` | 检索知识库 | `knowledge` | 打开的书本轮廓 |
| `platform_agent_detail` | 查看关联 Agent | `agent` | 双人/协作头像 |
| `platform_agent_talk` | 咨询关联 Agent | `agent` | 双人/协作头像 |
| `platform_plugin_{methodName}` | 调用插件：{methodName} | `plugin` | 圆角拼图块 |
| `platform_mcp_{pluginId}_{serverName}__{toolName}` | 调用 MCP：{toolName} | `mcp` | 节点网络 |
| 其他未映射工具 | 原始 `toolName` | `tool` | 通用扳手（兜底） |

动态工具采用前缀识别，不做逐条登记：

| 判定函数 | 匹配规则 | 结果 |
| --- | --- | --- |
| `isPlatformPluginTool(name)` | 小写后以 `platform_plugin_` 开头 | iconKey=`plugin`，label=`调用插件：{methodName}` |
| `isPlatformMcpTool(name)` | 小写后以 `platform_mcp_` 开头 | iconKey=`mcp`，label=`调用 MCP：{toolName}` |

> 重要：前缀判断必须**先于**通用归一分发。MCP 工具名含 `__{toolName}`，若先走"按末段匹配"，`platform_mcp_3_srv__read` 会被误判成本地 `read`（展示"读取文件"）。当前实现已将平台前缀判断放在 `toolIconKey` / `toolLabel` 的最前面。

---

## 4. 图标设计

统一规格：`24×24` viewBox、`fill="none"`、`stroke="currentColor"`、`stroke-width` 1.4–1.7、渲染尺寸 `15×15`。

| 图标标识 | 结构拆解 | 设计意图 |
| --- | --- | --- |
| `knowledge` | 打开的书本（左右页 + 中缝 + 文字线） | 一眼识别"知识库检索" |
| `plugin` | 圆角拼图块（顶部/左侧凸起） | 表达"可插拔的插件能力" |
| `mcp` | 六边形节点 + 中心节点 + 三个连接点 | 表达"MCP 工具网络" |
| `agent` | 人物头像 + 协作小人 + 连接弧线 | 表达"关联 Agent 协作" |

约束：

1. 全部内联在 `ElegantToolItem.vue` 的独立 `v-if` 分支中，不引入独立 SVG 文件，避免 Electron 打包差异。
2. 只使用 `currentColor`，完成态/执行态颜色由 `.elegant-tool-icon` 统一控制。
3. 执行中统一显示加载图标，完成后才切换静态图标。

---

## 5. 渲染效果

| 场景 | 工具行表现 | 展开内容 |
| --- | --- | --- |
| 检索知识库 | 书本图标 + `检索知识库` + （耗时） | 检索内容与引用 |
| 查看关联 Agent | 协作头像 + `查看关联 Agent` + （耗时） | Agent 详情 |
| 咨询关联 Agent | 协作头像 + `咨询关联 Agent` + （耗时） | 子 Agent 回答与子会话 ID |
| 调用插件 | 拼图图标 + `调用插件：{methodName}` + （耗时） | 插件返回结果 |
| 调用 MCP | 网络图标 + `调用 MCP：{toolName}` + （耗时） | MCP 返回结果 |

若模型在入参中携带 `__thought` / `_thought`，仍按现有规则以 `·` 追加意图文案，展示名称保持不变。

---

## 6. 实现位置

| 事项 | 位置 |
| --- | --- |
| 展示名称/图标映射与前缀识别 | `agentforge-desktop-ui/src/constants/toolMeta.js` |
| 图标 SVG 分支 | `agentforge-desktop-ui/src/modes/elegant/ElegantToolItem.vue` |
| 平台资源 Tool 组装 | `agentforge-desktop-server/.../account/agent/tools/PlatformResourceToolAssembler.java` |
| 平台工具描述生成 | `dt-ai-chat-server/.../desktop/service/impl/DesktopResourceSelectionServiceImpl.java` |
| 平台工具描述接口 | `POST /open/v1/desktop/resources/tools/describe` |
| 映射单测 | `agentforge-desktop-ui/tests/tool-meta.test.mjs` |

---

## 7. 扩展约定

1. 新增平台注解式 Tool 时，在 `TOOL_META` 中登记 `label` 与 `iconKey`，并在 `ElegantToolItem.vue` 补齐对应图标分支。
2. 新增平台动态 Tool 前缀时，优先增加 `isPlatformXxxTool` 前缀判断，而不是枚举工具名。
3. 展示名称与 `__thought` 是并列关系：名称识别工具，`__thought` 补充意图，不互相替代。
4. 展示名称仅影响工具行渲染，不参与搜索、不写入消息内容。

---

## 8. 验证

1. `node --test tests/tool-meta.test.mjs`：覆盖平台知识库、关联 Agent、插件前缀、MCP 前缀（含 `__read`/`__grep` 不被本地映射劫持）以及本地工具映射，全部通过。
2. `npx vite build`：构建通过。
3. 平台侧 `describeTools` 与 `tools/describe` 接口已由 `OpenDesktopResourceSelectionControllerTest` 与 `DesktopSdkClientTest` 覆盖。
