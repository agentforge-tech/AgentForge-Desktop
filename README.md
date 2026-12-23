# AgentForge Desktop

**English** | [简体中文](README.zh-CN.md)

A local-first AI agent workbench for macOS and Windows. One installed app bundles the Electron shell, an embedded Spring Boot backend, and a JRE 8 runtime — chat with an agent and run real tasks without touching a terminal or configuring a JDK.

For teams, the same repository ships an optional management backend and an OpenAI-compatible model gateway: admins hand out built-in models, meter usage by credits, and keep upstream keys on the server.

![Platform](https://img.shields.io/badge/platform-macOS%20%7C%20Windows-4f46e5)
![Electron](https://img.shields.io/badge/Electron-31-47848f)
![Vue](https://img.shields.io/badge/Vue-2.7-42b883)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-2.7-6db33f)
![Java](https://img.shields.io/badge/Java-8-e76f00)

## Screenshots

**The workbench** — session history and workspace groups on the left, streaming agent runs on the right:

<p align="center">
  <img src="docs/桌面版agent工作台设计实现/prd/assets/workbench-home.png" alt="AgentForge Desktop workbench" width="960">
</p>

<table>
  <tr>
    <td width="33%" valign="top" align="center">
      <img src="docs/桌面版agent工作台设计实现/prd/assets/workbench-tool-call.png" alt="Agent loop with tool calls and reasoning" width="100%"><br>
      <sub>Agent loop: live plan, tool-call cards, reasoning</sub>
    </td>
    <td width="33%" valign="top" align="center">
      <img src="docs/桌面版agent工作台设计实现/prd/assets/workbench-preview.png" alt="Artifact preview panel" width="100%"><br>
      <sub>Artifact bar with multi-tab side preview</sub>
    </td>
    <td width="33%" valign="top" align="center">
      <img src="docs/桌面版agent工作台设计实现/prd/assets/manage-dashboard.png" alt="Gateway usage dashboard" width="100%"><br>
      <sub>Control plane: usage and cost dashboard</sub>
    </td>
  </tr>
</table>

## Why

Most agent frameworks assume a server, a database, and a developer on call. AgentForge Desktop puts the whole runtime on your machine.

- **Zero setup** — bundled JRE and one-time token; no JDK, Maven, or database at runtime.
- **Local-first** — all data stays in `~/.agentforge-desktop`; SQLite replaces MySQL, server binds to `127.0.0.1` only.
- **Real agent loop** — streaming reasoning, tool calls, workspace-aware execution, cancellable runs. Not a chat wrapper.
- **One-click delivery** — JAR + JRE + Electron assembled for macOS arm64/x64 and Windows x64.

## Features

- **Agent workbench** — session history with pin/rename/fork, plan & context panel, markdown with code highlighting and one-click copy.
- **Follow-up conversations** — one session keeps full context; messages sent mid-run join the active run as course corrections.
- **Taskized execution** — stop/resume, reconnect streaming, running/approval/completed task board, scheduled tasks with per-task model/workspace, run history, rerun, and 3-day catch-up.
- **Local resources & multimodal** — insert images, files, and folders at the cursor; the agent reads local paths with `read_resource`.
- **Workspaces & skills** — bind a project folder per chat; global and workspace-level Skills, workspace wins on name conflicts.
- **Safety & permissions** — `ask_user` for open decisions, approval for high-risk shell commands, per-session default/full access modes.
- **Models & agents** — model CRUD with connectivity tests; optional platform account merges built-in and custom models with a live credit balance.
- **Output & preview** — multi-tab preview for Markdown/HTML/code/images/CSV/PDF with zoom, fullscreen, and reveal, persisted per session.
- **Local-first engineering** — config hot reload, checksum-verified SQLite migrations, `doctor`/build/package/verify scripts.

## Control Plane & Model Gateway

`agentforge-desktop-manage/` is a management backend plus OpenAI-compatible gateway for shared model access:

- **Admin console** — users and per-user API keys (hash only), model/channel/group CRUD, pricing, credit accounts, usage logs.
- **OpenAI-compatible gateway** — `/v1/models` and `/v1/chat/completions`, streaming and non-streaming, OpenAI/Anthropic/Xinference upstreams, prepay → settle → refund, `request_id` idempotency. Any OpenAI-style client plugs in with `baseUrl + apiKey + model`.
- **Routing strategies** — `PRIORITY`, `ROUND_ROBIN`, or `CACHE_STICKY` (default for new groups); affinity bindings persist in MySQL (`af_route_affinity`) with failover cooldown.
- **Metering & security** — per-call usage detail (tokens, cache ratio, credits, channel, latency); upstream keys AES-encrypted server-side, never leave the backend; client keys stored as SHA-256 only.
- **Operations** — unified `[gateway][requestId=...]` logs with latency/channel/tokens/credits; 5-minute channel timeout default.

## Architecture

```text
┌──────────────────────────────────────────────────────────────┐
│ Electron main process                                        │
│  · pick a free port / generate a one-time token              │
│  · spawn runtime/jre/bin/java -jar runtime/server/*.jar      │
│  · wait for /api/local/health, then expose IPC to renderer   │
└───────────────────────────────┬──────────────────────────────┘
                                │ IPC
┌───────────────────────────────▼──────────────────────────────┐
│ Renderer (Vue 2 + Vite + Element UI)                         │
│  · workbench, session history, model & agent pages           │
│  · API client attaches baseUrl + desktop token               │
└───────────────────────────────┬──────────────────────────────┘
                                │ HTTP / SSE (127.0.0.1)
┌───────────────────────────────▼──────────────────────────────┐
│ agentforge-desktop-server (Spring Boot 2.7 / Java 8)         │
│  · ChatController / Session / Message / Model / Agent APIs   │
│  · HarnessAgent + LocalRuntime, resource pipeline, SSE       │
│  · DesktopConfigStore + SQLite schema migrator               │
└──────────────────────────────────────────────────────────────┘
```

## Tech Stack

| Layer | Choice |
| --- | --- |
| Desktop shell | Electron 31 |
| Renderer | Vue 2.7, Vue Router 3, Vite 5, Element UI 2.15 |
| Markdown | markdown-it, highlight.js, KaTeX, DOMPurify |
| Backend | Spring Boot 2.7.18, Java 8, MyBatis 2.3 |
| Persistence | SQLite (sqlite-jdbc 3.46.x, desktop runtime); MySQL 8.0 (management backend / gateway) |
| Agent runtime | AgentForge `agentforge-agent-core`, `agentforge-harness-agent`, `agentforge-model-registry` |
| Model gateway | OpenAI-compatible `/v1`, OpenAI/Anthropic/Xinference upstream adapters, group routing (priority / round-robin / cache-affinity) |
| Packaging | spring-boot-maven-plugin, bundled JRE 8, electron-builder |

## Repository Layout

```text
agentforge-desktop-server/   Local Spring Boot backend (SSE, SQLite, agent runtime)
agentforge-desktop-ui/       Vue 2 renderer, Electron main process, build/package scripts
agentforge-desktop-manage/   Control plane: admin UI, model/channel/group management, OpenAI-compatible gateway
docs/                        Design notes, local debugging guides, and packaging docs
```

## Requirements

- Node.js 22+, npm 10+, Maven 3.9+, JDK 8 (Zulu 8 / Temurin 8 recommended)
- macOS (arm64/x64) or Windows x64

The build auto-detects a JDK at `/Library/Java/JavaVirtualMachines/zulu-8.jdk/Contents/Home` (override: `AGENTFORGE_DESKTOP_JAVA_HOME`). The first build installs AgentForge core artifacts from the source tree expected at `../../AgentForge` (override: `AGENTFORGE_HOME`).

## Getting Started

```bash
# 0. Read-only environment check: Node/npm/JDK 8/Maven/core artifacts/deps/runtime/disk
cd agentforge-desktop-ui
npm install
npm run doctor

# 1. Start the backend (default port 43179)
cd ../agentforge-desktop-server
mvn spring-boot:run

# 2. Start the desktop app against the local backend
cd ../agentforge-desktop-ui
npm run desktop:dev

# 3. Or build the JAR + embedded runtime and start everything at once
npm run desktop:dev:embedded

# 4. Package the app for the current machine
npm run package:current
```

If Electron downloads are slow, use a mirror:

```bash
ELECTRON_MIRROR=https://npmmirror.com/mirrors/electron/ npm install
```

The Vite dev server runs on `127.0.0.1:1420` and proxies `/api` to `127.0.0.1:43179` (override: `VITE_PROXY_TARGET`).

## Configuration and Data

| Item | Default location |
| --- | --- |
| Agent config | `~/.agentforge-desktop/conf/config.json` |
| Model config | `~/.agentforge-desktop/conf/models.json` |
| SQLite database | `~/.agentforge-desktop/data/agentforge-desktop.db` |
| Logs | `~/.agentforge-desktop/logs/` |
| Workspace | `~/.agentforge-desktop/workspace/` |

Env overrides: `AGENTFORGE_DESKTOP_ROOT_DIR` (data root), `AGENTFORGE_DESKTOP_CONFIG` (config file), `AGENTFORGE_DESKTOP_MODEL_API_KEY` (seed keys). A legacy `config.json` is split automatically into `conf/config.json` and `conf/models.json`.

## Packaging

```bash
# Current machine
npm run package:current

# macOS, both architectures
npm run package:mac -- --arch arm64
npm run package:mac -- --arch intel

# Windows x64 (on a Windows build machine)
npm run package:win-x64
```

macOS local packaging reuses `node_modules/electron/dist`. JRE locations can be overridden in `packaging.config.local.json`:

```json
{
  "jreHomes": {
    "mac-arm64": "/Library/Java/JavaVirtualMachines/zulu-8.jdk/Contents/Home",
    "mac-x64": "/path/to/macos-x64-jre-8/Contents/Home",
    "win-x64": "C:\\Tools\\jre8-win-x64"
  }
}
```

Use `npm run package:win-x64:cross` to build the Windows artifact from macOS, and `scripts/verify/*.mjs` to validate the produced package.

## Database Migrations

```bash
cd agentforge-desktop-server
./bin/upgrade-sqlite.sh            # apply pending scripts
./bin/upgrade-sqlite.sh --dry-run  # list pending scripts only
```

The embedded migrator applies versioned SQL at startup, records a SHA-256 checksum per script, and aborts startup if an applied script has changed. Management backend MySQL incremental SQL lives in `agentforge-desktop-manage/agentforge-desktop-backend/sql/increment/1.0/`.

## Documentation

- [Product handbook (user guide, Chinese)](docs/桌面版agent工作台设计实现/prd/AgentForge-Desktop产品文档手册（用户版）.md)
- [Design and implementation notes](docs/桌面版agent工作台设计实现/README.md)
- [Changelog](CHANGELOG.md)
- [Local development and verification commands](docs/桌面版agent工作台设计实现/研发文档/核心后端桌面工作台服务设计/快捷命令与联调验证.md)
- [Embedded desktop startup guide](docs/桌面版agent工作台设计实现/整体快捷流程梳理/本地调试/桌面端内置启动-desktop-dev-embedded.md)
- [Packaging for all three targets](docs/桌面版agent工作台设计实现/整体快捷流程梳理/本地调试/快捷一键打包-三端适配实现详解.md)
- [Local resources and multimodal capabilities](docs/桌面版agent工作台设计实现/研发文档/核心后端桌面工作台服务设计/输入框交互场景/文件上传与模态识别能力/AgentForge-Desktop本地资源输入与模态识别实现.md)
- [Model group routing strategy](docs/桌面版agent工作台设计实现/研发文档/核心后台管理系统设计/模块/网关模块设计/模型分组请求策略优化/模型分组请求策略优化.md)
- [Unified logging](docs/桌面版agent工作台设计实现/整体快捷流程梳理/本地调试/AgentForge-Desktop日志统一管控详解.md)
- [Startup initialization and SQLite migrations](docs/桌面版agent工作台设计实现/整体快捷流程梳理/本地调试/安装后启动初始化与SQLite增量SQL迁移详解.md)
- [Troubleshooting: stale JVM proxy failures](docs/桌面版agent工作台设计实现/异常问题记录/01、代理关闭后Java进程全部模型请求失败：JVM代理启动时固化导致SOCKS连接拒绝.md)
