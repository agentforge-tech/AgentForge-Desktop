# AgentForge Desktop Roadmap 维护指南

本目录用于维护 AgentForge Desktop 的开发路线图，并同步到 GitHub Issue。

- Roadmap 源文件：[`2026年AgentForge-Desktop的RoadMap.md`](./2026年AgentForge-Desktop的RoadMap.md)
- GitHub Issue：[AgentForge Desktop Development Roadmap](https://github.com/agentforge-tech/AgentForge-Desktop/issues/2)（`#2`）
- GitHub 仓库：`agentforge-tech/AgentForge-Desktop`

## 维护原则

- 以本地 `docs/roadmap/2026年AgentForge-Desktop的RoadMap.md` 为唯一内容源，GitHub Issue 只做展示和讨论。
- 本地文件使用相对链接；同步到 Issue 时由脚本转换为 GitHub 绝对链接并做 URL 编码。
- 功能完成后，将对应任务从 `[ ]` 更新为 `[x]`。
- 新增规划时，尽量放入已有的功能分组；只在确有新方向时增加一级分组。
- 如果有对应的 Issue 或 Pull Request，在任务后附上链接，便于跟踪进度。
- 每次更新本地文件后，同步 GitHub Issue，避免线上内容长期不一致。

## 目录结构

```text
docs/roadmap/
├── 2026年AgentForge-Desktop的RoadMap.md   # Roadmap 内容源
├── README.md                              # 本维护指南
└── sync_roadmap.py                        # 渲染 / 同步脚本
```

Roadmap 当前分为两条主线：

1. **本地工作台设计实现**：桌面壳与运行时、核心后端服务（对话/HITL/停止、Skill、工作空间、任务看板等）、前端交互与样式、方案调研、运营发布。
2. **工作台统一后台管理平台**：账号与额度、统一模型网关、系统配置、工作台模型拉取与请求选择。

## 日常维护流程

1. 编辑 `docs/roadmap/2026年AgentForge-Desktop的RoadMap.md`。
2. 预览 GitHub 渲染结果：

```bash
python3 docs/roadmap/sync_roadmap.py render github
```

3. 同步 GitHub Issue：

```bash
python3 docs/roadmap/sync_roadmap.py sync github
```

4. 检查线上 Issue：

```bash
gh issue view 2 --repo agentforge-tech/AgentForge-Desktop --web
```

## 首次创建 Roadmap Issue

当前 Issue 已存在（`#2`），无需重复创建。若需在新仓库重建：

```bash
python3 docs/roadmap/sync_roadmap.py render github > /tmp/afd-roadmap.md

gh issue create --repo agentforge-tech/AgentForge-Desktop \
  -t "AgentForge Desktop Development Roadmap" \
  -b "$(cat /tmp/afd-roadmap.md)"
```

创建后，将新 Issue 编号同步更新到：

- 本 README 的 Issue 链接；
- `sync_roadmap.py` 中 `PLATFORMS["github"]["command"]` 的 `issue edit` 编号。

## 常用命令

### 查看 Issue 信息

```bash
gh issue view 2 --repo agentforge-tech/AgentForge-Desktop
```

### 修改 Issue 标题

```bash
gh issue edit 2 --repo agentforge-tech/AgentForge-Desktop --title 'AgentForge Desktop Development Roadmap'
```

### 置顶 Issue

```bash
gh issue pin 2 --repo agentforge-tech/AgentForge-Desktop
```

### 检查 CLI 登录状态

```bash
gh auth status
```

如果 GitHub 登录已失效，重新授权：

```bash
gh auth login -h github.com -p https -w
```

## 常见问题

- 本地 Roadmap 的相对链接不能直接在 Issue 中打开，必须使用 `sync_roadmap.py render` 渲染后再同步。
- 链接目标包含半角括号时，本地文件中应使用 `%28` / `%29` 编码，避免破坏 Markdown 链接解析。
- 同步脚本默认渲染到 `master` 分支；如默认分支变更，需同步修改 `sync_roadmap.py` 中的分支名。
