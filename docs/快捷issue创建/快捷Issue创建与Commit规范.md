# 快捷 Issue 创建与 Commit 规范

> 用途：记录本次 Issue 创建的最初要求与执行方式，后续按同样方式快速复用。

---

## 1. 最初的需求（原文）

> 创建一个 issue 到 `https://github.com/agentforge-tech/AgentForge-Desktop/issues`，参考 `https://github.com/agentforge-tech/AgentForge/issues/2` 的 **issue 内容以及 commit 部分**。
>
> 本次 issue 就是**本地工作台统一后台管理系统**，核心目的：
> 1. 支持本地工作台用户登录；
> 2. 统一模型入口管控；
> 3. 提供本地工作台内置模型能力支持。

补充要求：

> 「涉及方案与提交」最好单独提交，不放在正文里。

### 本次落地能力摘要

- **统一平台管控模型**：桌面端登录后拉取脱敏模型投影，内置模型经统一网关调用，上游密钥不下发。
- **内置模型配置能力**：`LOCAL` 自定义模型与 `PLATFORM` 内置模型双来源合并展示，负数 ID 隔离。
- **开关配置**：`agentforge.desktop.account.platform-enabled` 控制平台接入；关闭时前端不展示登录入口，接口按未启用处理。

---

## 2. 按最初要求落地的做法

1. **参考 `AgentForge#2` 的正文结构**：背景 → 目标 → 需求范围 → 设计约束 → 非目标 → 验收标准。
2. **Issue 主题锁定三条核心目的**：用户登录、统一模型入口管控、内置模型能力支持；需求范围围绕这三条展开。
3. **「涉及方案与提交」单独发评论**：正文只保留一句指引，方案文档与 commit 记录放到评论中。
4. **文档链接用完整 commit SHA**：功能分支上的文档未合入主干前，用 `master` 会 404。
5. **完成后关闭 Issue**。
6. **同步 CHANGELOG**：按 `Added / Changed / Fixed` 记录本次能力与文档变更，保证 Issue、提交与发布记录一致。

---

## 3. Issue 正文模板（直接复制）

```markdown
## 背景

<!-- 现状是什么、痛点是什么、为什么现在要做 -->

## 目标

<!-- 一段话说明要建成什么，对应的核心目的逐条列出 -->

## 需求范围

1. **能力一**：…
2. **能力二**：…
3. **能力三**：…

## 设计约束

- 部署形态 / 技术栈 / 数据存储 / 安全边界 / 兼容要求

## 非目标（本 issue 不包含）

- …

## 验收标准

1. …
2. …

> 涉及方案与提交记录已单独发布在下方评论中。
```

写作要点：

- 背景写清「现状 → 问题 → 影响」。
- 目标与最初要做的核心目的对齐，不超过 5 条。
- 需求范围编号成条，与验收标准一一对应。
- 非目标显式列出，防止范围蔓延。
- 验收标准必须可测试、可判定。

---

## 4. 「涉及方案与提交」评论模板

```markdown
## 涉及方案与提交

- 设计方案（总纲）：[文档名](https://github.com/<owner>/<repo>/blob/<full-sha>/docs/<path>.md)
- 模块设计：[文档名](https://github.com/<owner>/<repo>/blob/<full-sha>/docs/<path>.md)

### 提交记录

- [<full-sha>](https://github.com/<owner>/<repo>/commit/<full-sha>) `[feat_1.0.x_N][<scope>][<摘要>]`
- [<full-sha>](https://github.com/<owner>/<repo>/commit/<full-sha>) `[docs_1.0.x_N][docs][<摘要>]`
```

---

## 5. 快捷命令

### 5.1 GitHub CLI

```bash
# 创建 issue
gh issue create \
  --repo agentforge-tech/AgentForge-Desktop \
  --title "[Feature] <中文标题>" \
  --body-file /tmp/issue.md

# 追加「涉及方案与提交」评论
gh issue comment <number> \
  --repo agentforge-tech/AgentForge-Desktop \
  --body-file /tmp/comment.md

# 查看 / 关闭
gh issue view <number> --repo agentforge-tech/AgentForge-Desktop
gh issue close <number> --repo agentforge-tech/AgentForge-Desktop
```

### 5.2 本地 github skill（写操作默认 dry-run）

```bash
cd ~/.opencode/skills/github

# 先预览 planned_command
python3 scripts/github_skill.py issue-create \
  --repo agentforge-tech/AgentForge-Desktop \
  --title "[Feature] <中文标题>" \
  --body-file /tmp/issue.md

# 确认无误后加 --apply
python3 scripts/github_skill.py issue-create \
  --repo agentforge-tech/AgentForge-Desktop \
  --title "[Feature] <中文标题>" \
  --body-file /tmp/issue.md \
  --apply
```

---

## 6. Commit 规范

### 6.1 标题格式

```text
[<type>_<version>_<seq>][<scope>][<中文摘要>]
```

| 段 | 说明 | 示例 |
| --- | --- | --- |
| `type` | `feat` / `fix` / `docs` / `chore` | `feat` |
| `version` | 版本线 | `1.0.x` |
| `seq` | 同版本线内递增序号 | `5` |
| `scope` | 涉及模块，多模块用 `/` | `agentforge-desktop-backend/agentforge-desktop-backend-ui/docs` |
| `摘要` | 中文，先结论后细节，分号分隔 | 见下方示例 |

### 6.2 示例

```text
[feat_1.0.x_5][agentforge-desktop-backend][桌面端后台管理系统]
[feat_1.0.x_5][agentforge-desktop-backend/agentforge-desktop-backend-ui/docs][系统配置与积分换算中心迭代：新增 system_config 表与增量 SQL，落地 SystemConfig 模块，网关计费改由 IPlatformConfig 动态读取；后台新增积分换算中心页面，积分流水来源/类型改中文展示；同步设计文档]
[docs_1.0.x_16][docs/repo][README 中英文同步最新工作台能力，补充权限模式切换与会话上下文恢复说明]
[chore_1.0.x_19][repo/gitignore][忽略本地 UI 验证脚手架 .navtest]
```

### 6.3 要点

- 一次提交一件事；代码、增量 SQL、文档、前端页面属于同一能力时可同提交。
- 摘要写清「做了什么 + 关键实现」，模块名、表名、关键类名、行为变化写具体。
- `scope` 用真实目录名：`agentforge-desktop-backend`、`agentforge-desktop-backend-ui`、`desktop-server`、`desktop-ui`、`docs`、`repo`。
- 不要把 issue 正文直接当 commit message。
- 需要关联时在提交正文写 `Refs #<issue>` / `Closes #<issue>`。

---

## 7. CHANGELOG 同步

- 位置：仓库根目录 `CHANGELOG.md`，新能力放在 `# release_1.0.x` 下对应版本段（未发布用 `Unreleased`）。
- 分类：新增能力写 `### Added`，行为调整写 `### Changed`，缺陷修复写 `### Fixed`。
- 条目格式：`- [<commit 短 SHA 或 feat_1.0.x_N>] <中文说明>：<关键实现 / 行为变化>`。
- 能力与文档同批更新：功能提交、增量 SQL、设计文档、Issue 评论与 CHANGELOG 保持一致。

示例：

```markdown
### Added

- [feat_1.0.x_5] 本地工作台统一后台管理系统：新增账号登录、用户 API Key、模型分组与渠道、渠道模型映射、内置模型、积分账户与流水、OpenAI 兼容网关、模型投影与 LOCAL/PLATFORM 双来源；支持 `agentforge.desktop.account.platform-enabled` 平台接入开关
- [docs] 新增《快捷 Issue 创建与 Commit 规范》：沉淀一页式 Issue 结构、涉及方案与提交独立评论、快捷命令与 Commit 标题格式
```

---

## 8. 自检清单

- [ ] 背景、目标与最初的核心目的（登录 / 模型入口管控 / 内置模型能力）一致。
- [ ] 需求范围编号成条，验收标准可测试。
- [ ] 非目标已列出。
- [ ] 「涉及方案与提交」作为独立评论，文档链接用完整 commit SHA。
- [ ] Commit 标题符合 `[type_version_seq][scope][摘要]`。
- [ ] CHANGELOG 已按 `Added / Changed / Fixed` 同步更新。
- [ ] 已 `git status` / `git diff` 确认无多余文件与密钥。
