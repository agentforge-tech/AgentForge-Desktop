# AgentForge Desktop

**English** | [简体中文](README.zh-CN.md)

A local-first AI agent workbench for macOS and Windows. AgentForge Desktop pairs a Vue 2 + Vite + Electron shell with an embedded Spring Boot backend and a bundled JRE 8 runtime, so users can install one app, start chatting with an agent, and never touch a terminal or configure a JDK.

![Platform](https://img.shields.io/badge/platform-macOS%20%7C%20Windows-4f46e5)
![Electron](https://img.shields.io/badge/Electron-31-47848f)
![Vue](https://img.shields.io/badge/Vue-2.7-42b883)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-2.7-6db33f)
![Java](https://img.shields.io/badge/Java-8-e76f00)

## Why AgentForge Desktop

Most agent frameworks assume a server, a database, and a developer on call. AgentForge Desktop takes the opposite route: the whole runtime lives on the user's machine.

- **Zero setup** — Electron launches the backend JAR on a free local port with a one-time token; no JDK, Maven, or database install required at runtime.
- **Local-first by design** — conversations, memories, and configuration stay in `~/.agentforge-desktop`. SQLite replaces MySQL, and the server binds to `127.0.0.1` only.
- **Real agent loop** — streaming reasoning, tool calls, workspace-aware execution, and cancellable runs, not a chat wrapper.
- **One-click delivery** — build scripts assemble the JAR, JRE, and Electron app for macOS arm64/x64 and Windows x64.

## Features

- **Agent workbench** — session history with pin/rename/delete, workspace groups, conversation forking, message navigation, plan/context panel, and a markdown detail pane with code highlighting and one-click copy; reopening a session restores its draft, model, workspace, resources, and permission mode.
- **Taskized execution** — streaming with reconnect, stop/resume, in-run instructions, a running/approval/completed task board, and cron/interval scheduled tasks with per-task model/workspace, run history, and rerun.
- **Local resources & multimodal** — insert local images, files, and folders at the cursor; images go to vision-capable models, text files are read into context, and the agent can read paths or folders with `read_resource`.
- **Workspaces & skills** — bind a project folder per conversation, import folders by path, start chats from a workspace group, and discover/import global or workspace Skills.
- **Safety & permissions** — `ask_user` questions, approval prompts for high-risk shell commands, resumable interrupted tool batches, and default/full-access permission modes persisted per session.
- **Models & agents** — model CRUD and connectivity/function-call tests; an optional platform account with credit balance and merged `PLATFORM`/`LOCAL` models; agent-level model sets, defaults, and memory windows.
- **Output & preview** — a resizable artifact preview panel with fullscreen/open-in-system/reveal/copy, plus debug and polished render modes.
- **Local-first engineering** — hot reload for `conf/config.json` and `conf/models.json`, checksum-verified SQLite migrations, and `doctor`/build/package/verify scripts.

## Control Plane & Model Gateway

The repository also ships `agentforge-desktop-manage/`, a management backend and OpenAI-compatible gateway for shared model access:

- **Admin & access control** — JWT admin login, per-user API keys (hash only), model/channel/group CRUD, channel model mappings, built-in model pricing, credit accounts, usage logs, and runtime platform configuration.
- **Gateway** — `/v1/models` and `/v1/chat/completions` with streaming and non-streaming responses, OpenAI/Anthropic upstream protocol adaptation, prepay → settle → refund accounting, and `request_id` idempotency.
- **Cache-affinity routing** — each group selects channels with `PRIORITY`, `ROUND_ROBIN`, or `CACHE_STICKY`. Cache-sticky derives a stable affinity key from the user key/session/model, keeps repeated requests on the same upstream channel, persists bindings in MySQL (`af_route_affinity`), and switches on channel failure with a cooldown. New groups default to cache-sticky.
- **Operations** — unified `[gateway][requestId=...]` start/end logs include latency, selected channel, tokens, credits, and error; channels default to a 5-minute timeout.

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
| Model gateway | OpenAI-compatible `/v1`, OpenAI/Anthropic upstream adapters, group routing (priority / round-robin / cache-affinity) |
| Packaging | spring-boot-maven-plugin, bundled JRE 8, electron-builder |

## Repository Layout

```text
agentforge-desktop-server/   Local Spring Boot backend (SSE, SQLite, agent runtime)
agentforge-desktop-ui/       Vue 2 renderer, Electron main process, build/package scripts
agentforge-desktop-manage/   Control plane: admin UI, model/channel/group management, OpenAI-compatible gateway
docs/                        Design notes, local debugging guides, and packaging docs
```

## Requirements

- Node.js 22+ and npm 10+
- JDK 8 (Zulu 8 or Temurin 8 recommended)
- Maven 3.9+
- macOS (arm64/x64) or Windows x64

The build scripts auto-detect a JDK at `/Library/Java/JavaVirtualMachines/zulu-8.jdk/Contents/Home`. Override it with `AGENTFORGE_DESKTOP_JAVA_HOME`.

The first build installs the AgentForge core artifacts into the local Maven repository. The source tree is expected at `../../AgentForge`; override with `AGENTFORGE_HOME`.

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

The Vite dev server runs on `127.0.0.1:1420` and proxies `/api` to `127.0.0.1:43179`. Point it elsewhere with `VITE_PROXY_TARGET`.

## Configuration and Data

| Item | Default location |
| --- | --- |
| Agent config | `~/.agentforge-desktop/conf/config.json` |
| Model config | `~/.agentforge-desktop/conf/models.json` |
| SQLite database | `~/.agentforge-desktop/data/agentforge-desktop.db` |
| Logs | `~/.agentforge-desktop/logs/` |
| Workspace | `~/.agentforge-desktop/workspace/` |

Override the data root with `AGENTFORGE_DESKTOP_ROOT_DIR`, or the config file with `AGENTFORGE_DESKTOP_CONFIG`. API keys can be seeded through `AGENTFORGE_DESKTOP_MODEL_API_KEY`.

Existing installations are migrated automatically: a legacy `config.json` is split into `conf/config.json` and `conf/models.json`.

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

macOS local packaging reuses `node_modules/electron/dist` instead of downloading Electron again. JRE locations can be overridden in `packaging.config.local.json`:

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

The embedded migrator applies versioned SQL automatically at startup, records each script with a SHA-256 checksum, and aborts startup if an already-applied script has changed.

Management backend MySQL incremental SQL lives in `agentforge-desktop-manage/agentforge-desktop-backend/sql/increment/1.0/`.

## Documentation

- [Design and implementation notes](docs/桌面版agent工作台设计实现/README.md)
- [Local resources and multimodal capabilities](docs/桌面版agent工作台设计实现/核心后端服务设计/输入框交互场景/文件上传与模态识别能力/AgentForge-Desktop本地资源输入与模态识别实现.md)
- [Model group routing strategy](docs/桌面版agent工作台设计实现/研发文档/核心后台管理系统设计/模块/网关模块设计/模型分组请求策略优化/模型分组请求策略优化.md)
- [Changelog](CHANGELOG.md)
- [Local development and verification commands](docs/桌面版agent工作台设计实现/快捷命令与联调验证.md)
- [Embedded desktop startup guide](docs/桌面版agent工作台设计实现/整体快捷流程梳理/本地调试/桌面端内置启动-desktop-dev-embedded.md)
- [Packaging for all three targets](docs/桌面版agent工作台设计实现/整体快捷流程梳理/本地调试/快捷一键打包-三端适配实现详解.md)
- [Unified logging](docs/桌面版agent工作台设计实现/整体快捷流程梳理/本地调试/AgentForge-Desktop日志统一管控详解.md)
- [Startup initialization and SQLite migrations](docs/桌面版agent工作台设计实现/整体快捷流程梳理/本地调试/安装后启动初始化与SQLite增量SQL迁移详解.md)
- [Troubleshooting: stale JVM proxy failures](docs/桌面版agent工作台设计实现/异常问题记录/01、代理关闭后Java进程全部模型请求失败：JVM代理启动时固化导致SOCKS连接拒绝.md)
