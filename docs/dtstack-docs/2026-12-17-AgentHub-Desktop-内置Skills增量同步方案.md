# AgentHub Desktop 内置 Skills 安装方案

> 日期：2026-12-17
>
> 范围：`agentforge-desktop-server` 内置 Skill 安装与覆盖
>
> 目标：启动时直接扫描 `resources/skills/*.zip`，按文件名顺序依次解压覆盖；不使用 manifest/state 文件

---

## 1. 背景

内置 Skill 通过安装包分发，放在：

```text
agentforge-desktop-server/src/main/resources/skills/
├── ags-open-office-skill.zip
└── ags-open-reach-skill.zip
```

应用每次启动时，需要把这些 ZIP 安装到全局 Skill 目录：

```text
~/.agenthub-desktop/skills/
```

要求：

- 只管理配置前缀（默认 `ags-`）的 Skill。
- 每次启动主动扫描资源目录，按文件名顺序依次安装。
- 已存在的同前缀目录先删除，再解压覆盖。
- 用户 Skill、工作空间 Skill 不受影响。
- 不引入 manifest、state、版本比对等额外机制。

---

## 2. 命名与配置

### 2.1 内置 Skill 前缀

前缀由后台配置控制：

```yaml
agentforge.desktop:
  skills:
    builtin-prefix: ags-
```

环境变量：

```bash
AGENTFORGE_DESKTOP_SKILLS_BUILTIN_PREFIX=ags-
```

规则：

| 场景 | 行为 |
| --- | --- |
| 未配置 | 默认 `ags-` |
| 空字符串 | 回退 `ags-` |
| 首尾空格 | `trim()` 后使用 |
| 清单 ZIP 名不匹配前缀 | 跳过该 ZIP，不安装 |

### 2.2 ZIP 命名

ZIP 文件名即 Skill 目录名：

```text
ags-open-office-skill.zip  →  ~/.agenthub-desktop/skills/ags-open-office-skill
ags-open-reach-skill.zip   →  ~/.agenthub-desktop/skills/ags-open-reach-skill
```

ZIP 内结构推荐：

```text
ags-open-office-skill/
├── SKILL.md
├── scripts/
└── ...
```

也兼容 `SKILL.md` 直接位于 ZIP 根目录的结构。

---

## 3. 安装流程

启动时由 `BuiltinSkillInstaller` 执行：

```text
① 获取全局 Skill 根目录
   root = desktopProperties.globalSkillRoot()
   Files.createDirectories(root)

② 获取文件锁
   root/.builtin-skills.lock
   拿不到锁 → 跳过，记录日志

③ 扫描 classpath:skills/*.zip
   过滤文件名以配置前缀开头的 ZIP
   按文件名升序排序

④ 依次安装
   for zip in sorted(zips):
       a. 复制 ZIP 到 root/.builtin-skills-staging/
       b. 解压到 staging/extract-<name>
       c. 定位包含 SKILL.md 的目录
       d. 若 root/<name> 已存在 → 删除
       e. 原子移动解压目录到 root/<name>
       f. 校验 root/<name>/SKILL.md 存在

⑤ 清理已下线内置 Skill
   扫描 root 下所有以配置前缀开头的目录
   不在本次 ZIP 列表中的 → 删除

⑥ 清理 staging 目录
```

说明：

- 每次启动都会重新解压覆盖，这是有意设计，保证安装包内的 Skill 始终是最新版本。
- 不使用 `manifest.json`、不使用 `.builtin-skills-state.json`。
- 删除/覆盖只针对配置前缀目录，例如 `ags-*`。

---

## 4. 安装目录

```text
~/.agenthub-desktop/skills/
├── ags-open-office-skill/          # 内置 Skill
├── ags-open-reach-skill/           # 内置 Skill
├── my-user-skill/                  # 用户 Skill，保持不动
├── .builtin-skills.lock            # 并发锁
└── .builtin-skills-staging/        # 解压临时目录
```

规则：

| 目录 | 处理 |
| --- | --- |
| `ags-*` 且本次 ZIP 存在 | 删除旧目录，覆盖安装 |
| `ags-*` 但本次 ZIP 不存在 | 视为已下线内置 Skill，删除 |
| 非 `ags-*` | 完全不触碰 |
| `.builtin-skills-*` | 内部目录，不参与清理 |

> 用户手动修改过的 `ags-*` 会在下次启动时被内置版本覆盖；如需自定义，请复制并改名。

---

## 5. 安全与原子性

复用 `SkillArchiveExtractor`：

| 校验 | 规则 |
| --- | --- |
| 路径穿越 | 拒绝绝对路径、`..`、`\0` |
| 解压大小 | 不超过 100MB |
| 文件数量 | 不超过 2000 |
| 必备文件 | 必须包含 `SKILL.md` |
| 垃圾文件 | 跳过 `.DS_Store`、`__MACOSX/` |
| 符号链接 | 不跟随符号链接 |

原子性：

- 先解压到 staging，再 `Files.move(..., ATOMIC_MOVE)` 到目标目录。
- 单个 Skill 失败时记录 ERROR，不影响其他已安装 Skill。
- staging 在本次同步结束后统一清理。
- 使用 `.builtin-skills.lock` 防止多进程重复解压。

---

## 6. 代码改造清单

| 模块 | 文件 | 职责 |
| --- | --- | --- |
| 配置 | `config/DesktopProperties.java` | 新增 `skills.builtin-prefix`，默认 `ags-` |
| 安装器 | `modules/skill/bootstrap/BuiltinSkillInstaller.java` | 启动时扫描 ZIP、覆盖安装、清理下线 Skill |
| 解压工具 | `modules/skill/util/SkillArchiveExtractor.java` | ZIP 安全解压、SKILL.md 定位、删除工具 |
| 手动导入 | `modules/skill/service/DesktopSkillLoader.java` | 复用 `SkillArchiveExtractor` |
| 配置 | `resources/application.yml` | 新增 `agentforge.desktop.skills.builtin-prefix` |
| 资源 | `resources/skills/*.zip` | 内置 Skill 包 |

---

## 7. 日志

统一前缀 `[builtin-skills]`，核心步骤：

```text
[builtin-skills] phase=start prefix=ags- zips=2
[builtin-skills] phase=install-start skill=ags-open-office-skill zip=ags-open-office-skill.zip
[builtin-skills] phase=install-done skill=ags-open-office-skill elapsedMs=1490 target=...
[builtin-skills] phase=remove-old skill=ags-open-office-skill target=...
[builtin-skills] phase=remove-obsolete skill=ags-old-skill path=...
[builtin-skills] phase=done installed=2 expected=[ags-open-office-skill, ags-open-reach-skill]
[builtin-skills] phase=skip reason=locked
[builtin-skills] phase=skip reason=no-zip prefix=ags-
[builtin-skills] phase=fail error=...
```

---

## 8. 验收用例

| 用例 | 预期 |
| --- | --- |
| 首次启动 | `skills/` 下出现全部 `ags-*`，包含 `SKILL.md` |
| 再次启动 | 重新解压覆盖，目录内容与安装包一致 |
| 新增 ZIP | 下次启动自动安装 |
| 删除 ZIP | 下次启动删除对应 `ags-*` 目录 |
| 用户 Skill `my-skill` | 始终存在，不被删除或修改 |
| ZIP 路径穿越 | 拒绝安装并记录错误 |
| 并发启动两个实例 | 只有一个实例执行安装，另一个跳过 |
| 前缀改为 `hub-` | 只安装 `hub-*.zip`，不再管理 `ags-*` |

---

## 9. 注意事项

1. 每次启动都会重新解压，大 ZIP 会产生少量启动耗时；当前两个内置 Skill 可接受。
2. 安装包升级后无需额外脚本，首次启动自动覆盖。
3. 不使用 manifest/state，排障只需看 `[builtin-skills]` 日志。
4. 只管理配置前缀目录，用户 Skill 安全。
5. 若后续需要版本比对/签名校验，再在当前流程上增量扩展。

---

## 10. 后续扩展

新增内置 Skill 不需要改代码、不需要加 manifest、不需要改状态文件。

### 10.1 标准步骤

1. 准备 Skill 目录，确保包含 `SKILL.md`：

```text
ags-xxx-skill/
├── SKILL.md
├── scripts/
└── ...
```

2. 打成 ZIP，ZIP 内保持顶层目录：

```text
ags-xxx-skill.zip
└── ags-xxx-skill/
    ├── SKILL.md
    └── ...
```

3. 放到资源目录：

```text
agentforge-desktop-server/src/main/resources/skills/ags-xxx-skill.zip
```

4. 重新构建/打包安装包。

5. 应用下次启动时自动：

```text
扫描 skills/*.zip
→ 过滤 ags- 前缀
→ 按文件名顺序解压
→ 覆盖安装到 ~/.agenthub-desktop/skills/ags-xxx-skill
```

### 10.2 命名要求

- ZIP 文件名必须以配置前缀开头，默认 `ags-`。
- ZIP 文件名去掉 `.zip` 后就是安装后的目录名。
- 例如 `ags-open-reach-skill.zip` → `~/.agenthub-desktop/skills/ags-open-reach-skill`。
- 若需要换前缀：

```yaml
agentforge.desktop:
  skills:
    builtin-prefix: hub-
```

则后续只识别 `hub-*.zip`，不再管理 `ags-*`。

### 10.3 升级与下线

| 操作 | 结果 |
| --- | --- |
| 替换同名 ZIP | 下次启动覆盖旧目录 |
| 新增 ZIP | 下次启动自动安装 |
| 删除 ZIP | 下次启动自动删除对应 `前缀*` 目录 |
| 用户自建非前缀 Skill | 始终保留 |

### 10.4 排障

| 现象 | 排查 |
| --- | --- |
| 没有安装 | 检查 ZIP 是否在 `resources/skills/`、文件名是否匹配前缀 |
| 安装后看不到 | 检查 ZIP 内是否有 `SKILL.md`，位置是否在根目录或唯一顶层目录 |
| 旧目录未删除 | 检查目录名是否以当前配置前缀开头 |
| 启动报错 | 查看 `[builtin-skills] phase=fail` 日志与 staging 目录 |
| 被跳过 | 查看 `phase=skip reason=locked` 或 `reason=no-zip` |

### 10.5 不建议的做法

- 不要手工修改 `~/.agenthub-desktop/skills/ags-*`，下次启动会被覆盖。
- 不要在安装包外依赖 manifest/state 文件，当前流程不读取。
- 不要把用户 Skill 放到 `ags-` 前缀下，避免被内置同步清理。
