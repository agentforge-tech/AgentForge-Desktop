# AgentForge Desktop：2026 RoadMap

> 目标仓库：`AgentForge-Desktop`
> 定位：基于 `agentforge-core` / `agentforge-harness` 打造的本地 Agent 工作台，对标 WorkBuddy / Codex 桌面版；同时提供一套统一后台管理平台，集中管控账号、内置模型、额度与网关。
> 说明：本文为**初版 RoadMap（方案评审稿）**，先梳理两大主线——**本地工作台设计实现** 与 **工作台统一后台管理平台**，并按能力点引用核心设计文档，后续持续补全。

**状态图例：**

- `[x]` 已有设计/实现文档

---

## 核心工程结构

本工程对应三块：桌面壳与服务、统一后台管理平台、设计文档。

```text
AgentForge-Desktop
├── agentforge-desktop-ui         # Electron + Vue2.7 + Vite 桌面壳与前端
│   ├── electron/                 # 主进程：拉起内置 JRE + Spring Boot、健康探测
│   ├── src/                      # 工作台 / 模型 / Agent 配置 / 账号面板
│   └── scripts/                  # 一键调试、三端打包、内置 JRE/服务准备
├── agentforge-desktop-server     # 本地桌面服务（Spring Boot 2.7 + MyBatis + SQLite）
│   ├── src/main/java/.../modules # chat / session / agent / model / skill / workspace ...
│   └── sql/                      # SQLite 增量迁移脚本
├── agentforge-desktop-manage     # 统一后台管理平台（控制面 + 数据面网关）
│   ├── agentforge-desktop-backend
│   │   ├── agentforge-desktop-backend-model   # 路由/计量/计费内核（无 Web 依赖）
│   │   ├── agentforge-desktop-backend-sdk     # 桌面端访问后台的开放接口 SDK
│   │   ├── agentforge-desktop-backend-server  # 后台业务 + 网关装配 + 唯一启动入口
│   │   └── agentforge-desktop-gateway         # OpenAI 兼容网关、协议适配、转发编排
│   └── agentforge-desktop-backend-ui          # Vue2 + Element UI 管理后台
└── docs                          # 设计文档 / 方案调研 / 运营
```

**两条主线：**

1）**本地工作台设计实现**：桌面壳 + 内置运行时 + Agent 核心交互能力，开箱即用的单用户本地工作台。

2）**工作台统一后台管理平台**：账号 / 内置模型 / 渠道 / 额度 / 网关 / 用量看板，支撑「内置模型 + 按账号统一管控」。

---

# 一、本地工作台设计实现

## 1.1 桌面壳与运行时

- [x] 桌面端内置启动（Electron 拉起内置 JRE + Spring Boot）：[桌面端内置启动-desktop-dev-embedded](../桌面版agent工作台设计实现/整体快捷流程梳理/本地调试/桌面端内置启动-desktop-dev-embedded.md)
- [x] 安装后启动初始化与 SQLite 增量迁移：[安装后启动初始化与SQLite增量SQL迁移详解](../桌面版agent工作台设计实现/整体快捷流程梳理/本地调试/安装后启动初始化与SQLite增量SQL迁移详解.md)
- [x] 日志统一管控：[AgentForge-Desktop日志统一管控详解](../桌面版agent工作台设计实现/整体快捷流程梳理/本地调试/AgentForge-Desktop日志统一管控详解.md)
- [x] 一键打包三端适配：[快捷一键打包-三端适配实现详解](../桌面版agent工作台设计实现/整体快捷流程梳理/本地调试/快捷一键打包-三端适配实现详解.md)
- [x] 前端打包配置统一管理：[前端打包配置文件统一管理](../桌面版agent工作台设计实现/研发文档/前端服务设计/前端打包配置/前端打包配置文件统一管理.md)
- [x] macOS 打包免审核原因分析：[macOS打包免审核原因分析](../桌面版agent工作台设计实现/研发文档/前端服务设计/前端打包配置/macOS打包免审核原因分析.md)
- [x] 快捷命令与联调验证：[快捷命令与联调验证](../桌面版agent工作台设计实现/研发文档/核心后端桌面工作台服务设计/快捷命令与联调验证.md)

## 1.2 核心后端桌面工作台服务

### 对话交互、HITL 与停止

- [x] 对话交互 / HITL / 停止整体实现详解：[AgentForge-Desktop对话交互、HITL与停止实现详解](../桌面版agent工作台设计实现/研发文档/核心后端桌面工作台服务设计/AgentForge-Desktop对话交互、HITL与停止实现详解.md)
- [x] 审核中断归属与重启恢复（SQLite Store）：[01、桌面端审核中断归属与重启恢复改造方案（SQLite Store）](../桌面版agent工作台设计实现/研发文档/核心后端桌面工作台服务设计/agent服务/审核中断/01、桌面端审核中断归属与重启恢复改造方案（SQLite%20Store）.md)
- [x] 会话标题智能生成：[AgentForge-Desktop会话标题智能生成调研与落地方案](../桌面版agent工作台设计实现/研发文档/核心后端桌面工作台服务设计/agent服务/对话交互/AgentForge-Desktop会话标题智能生成调研与落地方案.md)
- [x] 任务计划 Todo 列表展示：[AgentForge-Desktop任务计划Todo列表展示设计实现方案](../桌面版agent工作台设计实现/研发文档/核心后端桌面工作台服务设计/agent服务/对话交互/AgentForge-Desktop任务计划Todo列表展示设计实现方案.md)
- [x] 复制会话与消息分支：[AgentForge-Desktop复制会话与消息分支设计实现方案](../桌面版agent工作台设计实现/研发文档/核心后端桌面工作台服务设计/agent服务/对话交互/AgentForge-Desktop复制会话与消息分支设计实现方案.md)

### Skill 与输入框交互

- [x] Skill 设计实现：[AgentForge-Desktop-Skill设计实现方案](../桌面版agent工作台设计实现/研发文档/核心后端桌面工作台服务设计/skill/AgentForge-Desktop-Skill设计实现方案.md)
- [x] 输入框 Skill 唤起与指令：[AgentForge-Desktop输入框Skill唤起与指令实现方案](../桌面版agent工作台设计实现/研发文档/核心后端桌面工作台服务设计/输入框交互场景/skill唤起指令能力/AgentForge-Desktop输入框Skill唤起与指令实现方案.md)
- [x] 本地资源输入与模态识别：[AgentForge-Desktop本地资源输入与模态识别实现](../桌面版agent工作台设计实现/研发文档/核心后端桌面工作台服务设计/输入框交互场景/文件上传与模态识别能力/AgentForge-Desktop本地资源输入与模态识别实现.md)

### 工作空间与任务看板

- [x] 工作空间设计：[AgentForge-Desktop工作空间设计方案](../桌面版agent工作台设计实现/研发文档/核心后端桌面工作台服务设计/工作空间设计/AgentForge-Desktop工作空间设计方案.md)
- [x] 任务看板（右上角任务视角）：[任务看板（右上角任务视角）设计](../桌面版agent工作台设计实现/研发文档/核心后端桌面工作台服务设计/任务看板/任务看板（右上角任务视角）设计.md)

### 增强能力与系统配置

- [x] ripgrep 检测与一键安装：[AgentForge-Desktop增强能力（ripgrep）检测与一键安装方案](../桌面版agent工作台设计实现/研发文档/核心后端桌面工作台服务设计/增强能力/rg/AgentForge-Desktop增强能力（ripgrep）检测与一键安装方案.md)
- [x] 能力增强工具注入执行流程（shell 包装脚本链路）：[AgentForge-Desktop能力增强工具注入执行流程（shell 包装脚本链路）](../桌面版agent工作台设计实现/研发文档/核心后端桌面工作台服务设计/增强能力/rg/AgentForge-Desktop能力增强工具注入执行流程（shell%20包装脚本链路）.md)
- [x] 系统配置读取与扩展：[AgentForge-Desktop系统配置读取与扩展说明](../桌面版agent工作台设计实现/研发文档/核心后端桌面工作台服务设计/系统配置/AgentForge-Desktop系统配置读取与扩展说明.md)

## 1.3 前端服务设计

### 会话交互优化

- [x] 会话详情加载与首屏呈现优化：[会话详情加载与首屏呈现优化设计](../桌面版agent工作台设计实现/研发文档/前端服务设计/会话交互优化/会话详情加载与首屏呈现优化设计.md)
- [x] 长会话消息缩略导航：[长会话消息缩略导航设计](../桌面版agent工作台设计实现/研发文档/前端服务设计/会话交互优化/长会话消息缩略导航设计.md)
- [x] 过程区模型文本 Markdown 渲染优化：[过程区模型文本Markdown渲染优化](../桌面版agent工作台设计实现/研发文档/前端服务设计/会话交互优化/过程区模型文本Markdown渲染优化.md)
- [x] 任务完成提醒（Dock 跳动 / 任务栏闪烁）：[任务完成提醒（Dock跳动与任务栏闪烁）本地落地方案](../桌面版agent工作台设计实现/研发文档/前端服务设计/会话交互优化/任务完成提醒（Dock跳动与任务栏闪烁）本地落地方案.md)

### 桌面样式与本地化

- [x] 左侧多栏目折叠与动态高度：[左侧多栏目折叠与动态高度设计](../桌面版agent工作台设计实现/研发文档/前端服务设计/桌面样式优化/左侧多栏目折叠与动态高度设计.md)
- [x] 询问与审核确认卡片配色：[询问与审核确认卡片颜色样式优化方案](../桌面版agent工作台设计实现/研发文档/前端服务设计/桌面样式优化/询问与审核确认卡片颜色样式优化方案.md)
- [x] 本地工作台图标 & 工具名映射：[本地工作台图标&工具名映射](../桌面版agent工作台设计实现/研发文档/前端服务设计/本地工作台图标&工具名映射.md)

## 1.4 方案调研与问题沉淀

- [x] WorkBuddy 文件写入过程实时流式展现调研：[WorkBuddy文件写入过程实时流式展现调研与实现方案](../方案调研/workbuddy/WorkBuddy文件写入过程实时流式展现调研与实现方案.md)
- [x] 终端与 Agent 任务完成提醒交互调研：[终端与Agent任务完成提醒交互调研（Dock跳动、任务栏闪烁与桌面通知）](../方案调研/产品交互优化/终端与Agent任务完成提醒交互调研（Dock跳动、任务栏闪烁与桌面通知）.md)
- [x] 代理关闭后模型请求失败的 JVM 固化问题：[01、代理关闭后Java进程全部模型请求失败：JVM代理启动时固化导致SOCKS连接拒绝](../桌面版agent工作台设计实现/异常问题记录/01、代理关闭后Java进程全部模型请求失败：JVM代理启动时固化导致SOCKS连接拒绝.md)

## 1.5 运营与发布

- [x] Tag 一键发布安装包（三端）：[Tag 一键发布安装包(三端)](../桌面版agent工作台设计实现/运营/github运营/Tag%20一键发布安装包%28三端%29.md)

---

# 二、工作台统一后台管理平台

> 目标：内置模型 + 按账号统一管控。桌面端只登录账号、拉取「模型投影」、展示积分；真实模型密钥永不下发客户端；所有内置模型调用经统一网关代发，按 token 计量、按积分扣减、留存用量明细。

## 2.1 账号与额度

- [x] 用户账号与模型额度分配（总纲）：[用户账号与模型额度分配](../桌面版agent工作台设计实现/研发文档/核心后台管理系统设计/用户账号与模型额度分配.md)
  - 账号 / 积分账户 / 积分流水 / 模型分组 / 渠道 / 渠道模型映射 / 内置模型 / 用户 API Key / 用量明细
  - 免费模型、`unlimited` 不限积分、积分预扣 + 多退少补结算

## 2.2 统一模型网关

- [x] 网关模块设计（路由 / 协议 / 计量 / 结算）：[网关模块设计](../桌面版agent工作台设计实现/研发文档/核心后台管理系统设计/模块/网关模块设计/网关模块设计.md)
  - OpenAI 兼容对外、OpenAI/Anthropic 上游适配、流式/非流式
  - `code → af_model → af_group → 渠道映射 → 选道 → upstream_model_name` 路由
  - 预扣 / 结算 / 退款闭环，`request_id` 幂等

## 2.3 系统配置管控

- [x] 系统配置管控设计（`af_system_config` 热更新）：[系统配置管控设计](../桌面版agent工作台设计实现/研发文档/核心后台管理系统设计/模块/系统配置参数/系统配置管控设计.md)
  - 数据库 > yaml > 代码默认的读取优先级
  - `platform.tokens-per-credit` 等运行时参数可视化维护

## 2.4 工作台对接（模型拉取与请求选择）

- [x] 工作台模型拉取与请求选择流程：[AgentForge-Desktop工作台模型拉取与请求选择流程设计](../桌面版agent工作台设计实现/研发文档/核心后台管理系统设计/模块/用户工作台对接设计/AgentForge-Desktop工作台模型拉取与请求选择流程设计.md)
  - 模型投影 `/open/v1/desktop/models` 的可用性过滤与脱敏
  - 内置模型**负数 ID**（`code` 哈希取负）与本地正数 ID 隔离
  - 请求时负数 ID → `code` → 网关按 `code` 匹配内置模型、改写上游模型名
  - LOCAL / PLATFORM 双来源合并展示与可选范围
