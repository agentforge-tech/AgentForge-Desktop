# AgentForge-Desktop 任务计划右侧悬浮面板优化方案

> 文档定位：在《AgentForge-Desktop 任务计划 Todo 列表展示设计实现方案》基础上，对发布模式（elegant）下任务计划的展示位置与交互形态做优化。
>
> 核心变化：发布模式下 `todoplan` 计划不再出现在对话过程展开区，改为在对话区域右上角以悬浮卡片形式展示当前会话最新的计划，并支持展开 / 收拢。
>
> 目标代码：`agentforge-desktop-ui`

---

## 一、优化背景

初版方案采用「渲染期投影」：发布模式下把已完成的 `todoplan` 工具卡片在 `ElegantMessage` 过程时间线内投影为 `TodoBoard`。实际使用中存在以下体验问题：

1. 计划混在思考 / 工具过程展开区中，任务完成后随过程折叠，用户无法持续感知当前计划进度；
2. 同一轮多次调用 `todoplan` 会在对话流中留下多张计划快照，信息重复且拉长对话；
3. 过程区内的计划卡片与正文混排，视觉层级不够清晰。

因此本次优化把计划从「对话过程内容」调整为「对话级悬浮面板」，实现计划与对话内容的分离。

---

## 二、优化目标

1. **发布模式右侧常驻展示最新计划**：从当前会话所有消息中取最后一个有效的 `todoplan` 计划快照，实时刷新；
2. **对话过程区不再展示计划**：发布模式过程区过滤 `todoplan` 工具卡片，避免重复展示；调试模式保持原状；
3. **悬浮不占满侧边栏**：面板浮在对话区域右上角，不占用顶部到底部的整条侧边区域，无计划会话保持原有布局不变；
4. **支持展开 / 收拢**：默认展开，可收拢为小方形按钮，展开与收拢均有平滑过渡；
5. **视觉与可读性优化**：控制展开宽度与行距，避免英文单词被强制拆断。

---

## 三、最终交互形态

### 3.1 展示规则

| 场景 | 行为 |
| --- | --- |
| 发布模式 `elegant` 且存在有效计划 | 对话区域右上角显示悬浮计划面板 |
| 发布模式且无计划 / 计划非法 | 不显示面板，布局与优化前一致 |
| 调试模式 `debug` | 不显示右侧计划面板，调试过程区保持原样工具卡片 |
| 运行中新的 `todoplan` 调用开始 | 右侧面板立即刷新为最新计划入参快照 |
| 计划工具执行失败 / 入参非法 | `buildTodoCardPart` 返回 null，保留上一份有效计划 |
| 切换会话 / 新建任务 | 随 `messages` 变化自动刷新或隐藏 |
| 历史会话回放 | 由 `sessionReplay` 还原的 `tool_card` 直接参与推导，展示一致 |

### 3.2 展开态

- 位置：悬浮于对话区域右上角，初始 `top: 32px`、`right: 16px`；
- 宽度：`320px`，`min-width: 260px`，`max-width: calc(100% - 32px)`；
- 最大高度：`calc(100% - 48px)`，超出滚动；
- 外观：圆角卡片、浅边框、阴影、半透明背景模糊；
- 头部：标题「计划」、完成进度 `已完成/有效总数`、折叠箭头，头部可点击收拢；
- 列表：序号状态图标 + 内容，状态分为待处理 / 进行中 / 已完成 / 已取消；
- 文本：`word-break: normal` + `overflow-wrap: break-word`，避免 `README.md` 等英文词被拆断。

### 3.3 收拢态

- 点击头部收拢为 `40px × 40px` 小方形悬浮按钮，展示清单图标；
- 收拢态与右侧保持 `24px` 间距（展开态为 `16px`）；
- hover 时有边框与阴影反馈，`title` / `aria-label` 提示「展开计划 已完成/总数」；
- 再次点击恢复展开态；
- 默认状态为展开。

### 3.4 视觉与过渡

- 展开 / 收拢过渡：`width`、`padding`、`border-radius`、`right` 均使用 `0.18s ease`；
- 已完成状态使用绿色圆形勾选图标；
- 进行中状态使用主色 loading 图标并加粗内容；
- 待处理与已取消状态弱化展示，已取消内容带删除线。

---

## 四、实现说明

### 4.1 新增 `PlanSidePanel.vue`

文件：`agentforge-desktop-ui/src/components/PlanSidePanel.vue`

职责：

- 接收 `state`（`buildTodoCardPart` 投影结果）；
- 维护本地展开状态 `open`，默认 `true`；
- 展示进度、计划列表与状态图标；
- 提供展开 / 收拢切换与进度提示。

### 4.2 `ChatWorkbench.vue` 推导最新计划

文件：`agentforge-desktop-ui/src/pages/workbench/ChatWorkbench.vue`

新增计算属性 `latestTodoPlan`：

- 仅在 `mode === 'elegant'` 时生效；
- 从 `messages` 倒序遍历助理消息，从 `parts` 倒序遍历 `tool_card`；
- 使用现有 `buildTodoCardPart(part)` 投影，返回第一个 `visible` 的计划；
- 不修改原始 `message.parts` 数据，保持调试模式与历史回放一致。

布局调整：

- 新增 `.chat-stage-row` 作为对话区域与悬浮面板的定位容器；
- `<PlanSidePanel v-if="latestTodoPlan" :state="latestTodoPlan" />` 作为 `.chat-stage-row` 的绝对定位子元素。

### 4.3 `ElegantMessage.vue` 过滤过程区计划

文件：`agentforge-desktop-ui/src/modes/elegant/ElegantMessage.vue`

- 移除 `TodoBoard` 投影分支与相关导入；
- `thinkParts` 中过滤 `toolName === TODOPLAN` 的 `tool_card`，发布模式过程区不再出现计划条目；
- 调试模式 `DebugMessage.vue` 未改动，仍展示原始工具卡片。

### 4.4 `chat.css` 定位容器

文件：`agentforge-desktop-ui/src/styles/chat.css`

新增：

```css
.chat-stage-row {
  position: relative;
  display: flex;
  flex: 1;
  min-height: 0;
  min-width: 0;
}

.chat-stage-row > .conversation-stage {
  flex: 1;
  min-width: 0;
}
```

`position: relative` 为悬浮面板提供定位上下文，对话主区域仍占满整行宽度。

---

## 五、兼容性与边界

1. **不新增 SSE 事件 / 数据表 / 回放结构**：继续复用 `tool_call` 与 `buildTodoCardPart`；
2. **模式切换安全**：原始数据始终保留 `tool_card`，切换调试模式即可恢复工具卡片展示；
3. **无计划会话零影响**：`latestTodoPlan` 为空时不渲染面板；
4. **失败降级**：`todoplan` 执行失败（`description === '工具执行失败'`）或入参非法时返回 null，自动回退到上一份有效计划；
5. **长文本**：单条内容过长时正常换行，卡片最大高度内滚动，不无限撑高页面。

---

## 六、验证方案

### 6.1 构建验证

```bash
cd agentforge-desktop-ui
npm run build
```

### 6.2 现有自动化测试

```bash
cd agentforge-desktop-ui
node --test tests/account-gate.test.mjs
```

### 6.3 手工测试 Prompt

```text
请完成一个多步骤任务，并使用 todoplan 维护任务计划：
1. 先调用 todoplan 输出完整的三步计划；
2. 每完成一步立即再次调用 todoplan，把该步骤更新为已完成（提交包含全部步骤的最新计划），不要只在文字里汇报进度；
3. 最终输出完成总结。

任务内容：
1. 在当前工作空间创建 plan-test/README.md，写入 "# Plan Test"；
2. 创建 plan-test/hello.txt，写入 "hello agentforge"；
3. 读取两个文件并校验内容是否正确。
```

### 6.4 验收点

1. 发布模式右侧出现悬浮「计划」卡片，并随 `todoplan` 调用实时刷新；
2. 对话过程展开区不再出现计划条目或 `todoplan` 工具卡片；
3. 切到调试模式可看到 `todoplan` 工具卡片，切回发布模式恢复右侧计划卡片；
4. 点击头部可收拢为 40×40 方形按钮，收拢态右侧保留 24px 间距，再点击恢复展开；
5. 无计划会话不显示面板，原布局不变；
6. 历史会话重新打开后仍能在右侧展示最新计划。

---

整理者：长路　创建时间：2026.12.15
