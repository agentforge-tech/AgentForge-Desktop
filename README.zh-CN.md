# AgentForge Desktop

[English](README.md) | **简体中文**

面向 macOS 与 Windows 的本地优先 AI Agent 工作台。一个安装包内置 Electron 桌面壳、Spring Boot 后端与 JRE 8 运行时——装好即与 Agent 对话、执行真实任务，无需终端，无需配置 JDK。

面向团队，仓库还内置可选的管理后台与 OpenAI 兼容模型网关：管理员统一发放内置模型、按账号积分计量、上游密钥留在服务端。

![Platform](https://img.shields.io/badge/platform-macOS%20%7C%20Windows-4f46e5)
![Electron](https://img.shields.io/badge/Electron-31-47848f)
![Vue](https://img.shields.io/badge/Vue-2.7-42b883)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-2.7-6db33f)
![Java](https://img.shields.io/badge/Java-8-e76f00)

## 界面预览

**本地工作台**——左侧任务与工作空间分组，右侧流式对话详情：

<p align="center">
  <img src="docs/桌面版agent工作台设计实现/prd/assets/workbench-home.png" alt="AgentForge Desktop 工作台主界面" width="960">
</p>

<table>
  <tr>
    <td width="33%" valign="top" align="center">
      <img src="docs/桌面版agent工作台设计实现/prd/assets/workbench-tool-call.png" alt="Agent 循环：计划、工具调用与深度思考" width="100%"><br>
      <sub>Agent 循环：计划栏、工具调用卡片、深度思考</sub>
    </td>
    <td width="33%" valign="top" align="center">
      <img src="docs/桌面版agent工作台设计实现/prd/assets/workbench-preview.png" alt="产物预览面板" width="100%"><br>
      <sub>产物栏与右侧多标签预览面板</sub>
    </td>
    <td width="33%" valign="top" align="center">
      <img src="docs/桌面版agent工作台设计实现/prd/assets/manage-dashboard.png" alt="网关用量看板" width="100%"><br>
      <sub>管理后台：用量与成本看板</sub>
    </td>
  </tr>
</table>

## 为什么选择它

多数 Agent 框架默认你需要一台服务器、一个数据库和随时待命的开发者。AgentForge Desktop 把整套运行时放到你自己的机器上。

- **零配置**——内置 JRE 与一次性 Token，运行期不需要 JDK、Maven 或数据库。
- **本地优先**——数据全部留在 `~/.agentforge-desktop`；SQLite 取代 MySQL，服务只监听 `127.0.0.1`。
- **真正的 Agent 循环**——流式推理、工具调用、工作区感知执行、可随时取消，不是聊天接口封装。
- **一键交付**——JAR + JRE + Electron 自动组装，覆盖 macOS arm64/x64 与 Windows x64。

## 功能特性

- **Agent 工作台**——会话置顶/重命名/Fork、计划与上下文面板、代码高亮与一键复制的对话详情。
- **连续对话**——同一会话保留完整上下文；运行中发新消息并入当前运行，随时纠偏。
- **任务化执行**——停止/恢复、断线续流、运行中/等待审批/已完成看板、任务级模型与工作空间的定时任务、运行记录与重跑、近 3 天错过的执行自动补齐。
- **本地资源与多模态**——光标处插入图片/文件/文件夹，Agent 可用 `read_resource` 读取本机路径。
- **工作空间与技能**——每个会话绑定项目目录；全局与工作空间两级 Skill，同名时空间级优先。
- **安全与权限**——分歧时 `ask_user` 提问、高危命令先审批、会话级默认/完全访问权限。
- **模型与 Agent 配置**——模型增删改查与连通性测试；平台账号合并内置/自定义模型并实时展示积分。
- **产物与预览**——多标签预览 Markdown/HTML/代码/图片/CSV/PDF，支持缩放、全屏、定位，状态随会话持久化。
- **本地化工程**——配置热加载、带校验和的 SQLite 增量迁移、`doctor`/构建/打包/校验脚本。

## 管理后台与模型网关

`agentforge-desktop-manage/` 提供共享模型访问的管理后台 + OpenAI 兼容网关：

- **管理控制台**——用户与 API Key（仅存哈希）、模型/渠道/分组管理、计费配置、积分账户、用量明细。
- **OpenAI 兼容网关**——`/v1/models` 与 `/v1/chat/completions`，流式/非流式，OpenAI/Anthropic/Xinference 上游，预扣 → 结算 → 退款、`request_id` 幂等；任意客户端 `baseUrl + apiKey + model` 即可接入。
- **路由策略**——`PRIORITY` / `ROUND_ROBIN` / `CACHE_STICKY`（新分组默认）；亲和绑定持久化到 MySQL（`af_route_affinity`），失败冷却切换。
- **计量与安全**——每次调用留 token/缓存/积分/渠道/耗时明细；上游密钥 AES 加密永不出后台，用户 Key 只存 SHA-256。
- **可观测**——统一 `[gateway][requestId=...]` 日志，渠道默认超时 5 分钟。

## 架构

```text
┌──────────────────────────────────────────────────────────────┐
│ Electron 主进程                                              │
│  · 选择空闲端口 / 生成一次性 Token                            │
│  · 拉起 runtime/jre/bin/java -jar runtime/server/*.jar        │
│  · 等待 /api/local/health 就绪，通过 IPC 暴露给渲染进程       │
└───────────────────────────────┬──────────────────────────────┘
                                │ IPC
┌───────────────────────────────▼──────────────────────────────┐
│ 渲染进程（Vue 2 + Vite + Element UI）                         │
│  · 工作台、会话历史、模型与 Agent 配置页                      │
│  · API Client 统一附加 baseUrl 与桌面 Token                   │
└───────────────────────────────┬──────────────────────────────┘
                                │ HTTP / SSE（127.0.0.1）
┌───────────────────────────────▼──────────────────────────────┐
│ agentforge-desktop-server（Spring Boot 2.7 / Java 8）         │
│  · Chat / Session / Message / Model / Agent 接口              │
│  · HarnessAgent + LocalRuntime、资源装配链路、SSE 协议        │
│  · DesktopConfigStore 与 SQLite 迁移器                        │
└──────────────────────────────────────────────────────────────┘
```

## 技术栈

| 层 | 选型 |
| --- | --- |
| 桌面壳 | Electron 31 |
| 前端 | Vue 2.7、Vue Router 3、Vite 5、Element UI 2.15 |
| Markdown | markdown-it、highlight.js、KaTeX、DOMPurify |
| 后端 | Spring Boot 2.7.18、Java 8、MyBatis 2.3 |
| 持久化 | SQLite（sqlite-jdbc 3.46.x，桌面运行时）；MySQL 8.0（管理后台/网关） |
| Agent 运行时 | AgentForge `agentforge-agent-core`、`agentforge-harness-agent`、`agentforge-model-registry` |
| 模型网关 | OpenAI 兼容 `/v1`、OpenAI/Anthropic/Xinference 上游适配、分组路由（优先级 / 轮询 / 缓存亲和） |
| 打包 | spring-boot-maven-plugin、内置 JRE 8、electron-builder |

## 仓库结构

```text
agentforge-desktop-server/   本地 Spring Boot 后端（SSE、SQLite、Agent 运行时）
agentforge-desktop-ui/       Vue 2 渲染层、Electron 主进程、构建与打包脚本
agentforge-desktop-manage/   管理后台：Admin UI、模型/渠道/分组管理、OpenAI 兼容网关
docs/                        设计说明、本地调试指南与打包文档
```

## 环境要求

- Node.js 22+、npm 10+、Maven 3.9+、JDK 8（推荐 Zulu 8 / Temurin 8）
- macOS（arm64/x64）或 Windows x64

构建自动识别 `/Library/Java/JavaVirtualMachines/zulu-8.jdk/Contents/Home`（可用 `AGENTFORGE_DESKTOP_JAVA_HOME` 覆盖）。首次构建会从 `../../AgentForge` 源码安装核心构件到本地 Maven 仓库（可用 `AGENTFORGE_HOME` 覆盖）。

## 快速开始

```bash
# 0. 只读环境体检：Node/npm/JDK 8/Maven/核心构件/依赖/runtime/磁盘
cd agentforge-desktop-ui
npm install
npm run doctor

# 1. 启动后端（默认端口 43179）
cd ../agentforge-desktop-server
mvn spring-boot:run

# 2. 启动桌面端并连接本机后端
cd ../agentforge-desktop-ui
npm run desktop:dev

# 3. 或一键构建 JAR + 内置运行时并启动全部服务
npm run desktop:dev:embedded

# 4. 为当前机器打包
npm run package:current
```

Electron 下载缓慢时可使用镜像：

```bash
ELECTRON_MIRROR=https://npmmirror.com/mirrors/electron/ npm install
```

Vite 开发服务器运行在 `127.0.0.1:1420`，`/api` 代理到 `127.0.0.1:43179`（可用 `VITE_PROXY_TARGET` 覆盖）。

## 配置与数据

| 项目 | 默认位置 |
| --- | --- |
| Agent 配置 | `~/.agentforge-desktop/conf/config.json` |
| 模型配置 | `~/.agentforge-desktop/conf/models.json` |
| SQLite 数据库 | `~/.agentforge-desktop/data/agentforge-desktop.db` |
| 日志 | `~/.agentforge-desktop/logs/` |
| 工作区 | `~/.agentforge-desktop/workspace/` |

环境变量覆盖：`AGENTFORGE_DESKTOP_ROOT_DIR`（数据根目录）、`AGENTFORGE_DESKTOP_CONFIG`（配置文件）、`AGENTFORGE_DESKTOP_MODEL_API_KEY`（预置 Key）。旧版 `config.json` 会自动拆分为 `conf/config.json` 与 `conf/models.json`。

## 打包

```bash
# 当前机器
npm run package:current

# macOS 双架构
npm run package:mac -- --arch arm64
npm run package:mac -- --arch intel

# Windows x64（在 Windows 构建机上）
npm run package:win-x64
```

macOS 本地打包复用 `node_modules/electron/dist`。JRE 路径可通过 `packaging.config.local.json` 覆盖：

```json
{
  "jreHomes": {
    "mac-arm64": "/Library/Java/JavaVirtualMachines/zulu-8.jdk/Contents/Home",
    "mac-x64": "/path/to/macos-x64-jre-8/Contents/Home",
    "win-x64": "C:\\Tools\\jre8-win-x64"
  }
}
```

在 macOS 上构建 Windows 产物用 `npm run package:win-x64:cross`，产物校验用 `scripts/verify/*.mjs`。

## 数据库迁移

```bash
cd agentforge-desktop-server
./bin/upgrade-sqlite.sh            # 执行未执行脚本
./bin/upgrade-sqlite.sh --dry-run  # 只查看待执行脚本
```

内置迁移器启动时自动执行版本化 SQL，记录每个脚本的 SHA-256 校验和；已执行脚本被改动则启动失败。管理后台 MySQL 增量 SQL 位于 `agentforge-desktop-manage/agentforge-desktop-backend/sql/increment/1.0/`。

## 文档

- [产品文档手册（用户版）](docs/桌面版agent工作台设计实现/prd/AgentForge-Desktop产品文档手册（用户版）.md)
- [设计与实现方案](docs/桌面版agent工作台设计实现/README.md)
- [更新日志](CHANGELOG.md)
- [快捷命令与联调验证](docs/桌面版agent工作台设计实现/研发文档/核心后端桌面工作台服务设计/快捷命令与联调验证.md)
- [桌面端内置启动](docs/桌面版agent工作台设计实现/整体快捷流程梳理/本地调试/桌面端内置启动-desktop-dev-embedded.md)
- [快捷一键打包-三端适配](docs/桌面版agent工作台设计实现/整体快捷流程梳理/本地调试/快捷一键打包-三端适配实现详解.md)
- [本地资源输入与模态识别实现](docs/桌面版agent工作台设计实现/研发文档/核心后端桌面工作台服务设计/输入框交互场景/文件上传与模态识别能力/AgentForge-Desktop本地资源输入与模态识别实现.md)
- [模型分组请求策略优化](docs/桌面版agent工作台设计实现/研发文档/核心后台管理系统设计/模块/网关模块设计/模型分组请求策略优化/模型分组请求策略优化.md)
- [日志统一管控](docs/桌面版agent工作台设计实现/整体快捷流程梳理/本地调试/AgentForge-Desktop日志统一管控详解.md)
- [安装后启动初始化与 SQLite 增量迁移](docs/桌面版agent工作台设计实现/整体快捷流程梳理/本地调试/安装后启动初始化与SQLite增量SQL迁移详解.md)
- [异常问题记录：代理关闭导致 JVM SOCKS 请求失败](docs/桌面版agent工作台设计实现/异常问题记录/01、代理关闭后Java进程全部模型请求失败：JVM代理启动时固化导致SOCKS连接拒绝.md)
