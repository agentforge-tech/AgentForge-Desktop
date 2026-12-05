# Tag 一键发布安装包（GitHub Release Assets）

本文说明 AgentForge Desktop 如何做到「推一个 `v*` tag → GitHub Actions 自动打出三端安装包 → Release 的 Assets 里直接可下载」，以及日常一键发布、覆盖重发、排障与安全实践。

目标效果：

- 推送一个 tag（例如 `v1.0.0`）即可触发发布，无需手工上传安装包。
- Release 页面 Assets 中直接包含 macOS（Apple Silicon / Intel）与 Windows 安装包。
- 版本号自动取自 tag，安装包文件名带版本号，可回溯。

示例（已实际产出）：

```text
https://github.com/agentforge-tech/AgentForge-Desktop/releases/tag/v1.0.0

Assets:
  AgentForge.Desktop-1.0.0-mac-apple-silicon-arm64.dmg
  AgentForge.Desktop-1.0.0-mac-intel-x64.dmg
  AgentForge.Desktop-1.0.0-win-x64.exe
```

> 注意：文件名里产品名是 `AgentForge Desktop`（含空格），但 GitHub 在 artifact 传输链路中会把空格替换为点，因此 Assets 实际显示为 `AgentForge.Desktop-...`。这是正常现象。

---

## 1. 整体原理

一键发布依赖三段式流水线：

```text
git push origin v1.0.0
  └─> GitHub Actions: .github/workflows/release.yml            (tag 触发)
        ├─> job: package   (矩阵 3 个 runner)
        │     ├─ mac-arm64  (macos-15)
        │     ├─ mac-x64    (macos-15-intel)
        │     └─ win-x64    (windows-2022)
        │        每一步:
        │          set-release-version.mjs  -> 用 tag 写入 package.json version
        │          npm run package:<target> -> 构建 server/JRE + electron-builder + 校验
        │          upload-artifact          -> 上传单个安装包
        └─> job: release   (ubuntu-24.04)
              download-artifact             -> 汇总三端安装包
              校验恰好 3 个文件且三平台齐全
              gh release create/upload      -> 生成 Release 并挂上 Assets
```

关键点：

1. **只有 tag 推送才触发**（`on.push.tags: 'v*'`），普通分支提交不会误发版。
2. **矩阵并行构建三端**，任一平台失败则 `release` job 不会执行（`needs: package`），避免发布残缺 Release。
3. **版本号唯一来源是 tag**：`set-release-version.mjs` 从 `GITHUB_REF_NAME` 读取 tag，去掉 `v` 写入 `package.json`。
4. **Assets 用官方 CLI 上传**：`gh release create` / `gh release upload`，使用仓库内置 `GITHUB_TOKEN`（`permissions: contents: write`），无需额外密钥。
5. `gh release create ... --verify-tag` 保证 Release 一定对应一个已存在 tag。

---

## 2. 前置条件

| 项目 | 要求 |
| --- | --- |
| 触发 tag | 形如 `v1.2.3`，必须匹配 `^v\d+\.\d+\.\d+$` |
| 工作流文件 | `.github/workflows/release.yml` 已提交到被 tag 的提交 |
| 推送权限 | 本地对 `origin` 有推送权限（本仓库用 SSH） |
| Actions 权限 | 仓库 Settings → Actions → Workflow permissions 允许写（`contents: write`，工作流内已声明） |
| Java / Node | 工作流内安装 Zulu JDK 8 与 Node 20，无需本地环境 |
| 框架依赖 | 后端依赖 Maven Central 已发布的 `AgentForge 1.0.4`，CI 不再检出框架源码 |

工作流对 tag 上**当时的提交内容**生效。若 tag 指向的提交里没有最新 `release.yml`，运行的就是旧逻辑。因此改完工作流后必须让 tag 指向含该改动的提交。

---

## 3. 关键文件与职责

| 文件 | 职责 |
| --- | --- |
| `.github/workflows/release.yml` | tag 触发、三端矩阵构建、汇总、创建 Release 并上传 Assets |
| `agentforge-desktop-ui/scripts/package/set-release-version.mjs` | 从 tag 派生版本号写入 `package.json` |
| `agentforge-desktop-ui/scripts/package/package-desktop.mjs` | 单平台打包入口 |
| `agentforge-desktop-ui/scripts/build/build-server.mjs` | 构建后端 `agentforge-desktop-server.jar` |
| `agentforge-desktop-ui/scripts/verify/verify-mac-package.mjs` | macOS 包校验（按当前版本精确匹配产物） |
| `agentforge-desktop-ui/scripts/verify/verify-win-package.mjs` | Windows 包校验（按当前版本精确匹配产物） |
| `agentforge-desktop-server/pom.xml` | `<agentforge.version>1.0.4</agentforge.version>` |
| `agentforge-desktop-ui/scripts/lib/maven.mjs` | `frameworkVersion`、隔离 Maven settings、依赖构件路径 |

### 3.1 版本号如何进入安装包

```bash
node scripts/package/set-release-version.mjs      # 读 GITHUB_REF_NAME，如 v1.0.0
# -> package.json 的 version 变为 1.0.0
```

`electron-builder` 的产物名模板：

```json
"artifactName": "${productName}-${version}-${os}-${arch}.${ext}"
```

所以 `v1.0.0` 会生成 `AgentForge Desktop-1.0.0-mac-apple-silicon-arm64.dmg` 一类文件名。

### 3.2 Release 汇总逻辑（release job）

```bash
# 汇总三端上传的 artifact
download-artifact(pattern: installer-*, merge-multiple: true)

# 必须恰好 3 个文件，且三平台各一个
test "$(find release-assets -maxdepth 1 -type f | wc -l)" -eq 3
test -n "$(find release-assets -name '*-mac-apple-silicon-arm64.dmg' -print -quit)"
test -n "$(find release-assets -name '*-mac-intel-x64.dmg' -print -quit)"
test -n "$(find release-assets -name '*-win-x64.exe' -print -quit)"

# 已存在 Release 则追加资产，否则新建
if gh release view "$GITHUB_REF_NAME" ...; then
  gh release upload "$GITHUB_REF_NAME" release-assets/* ...
else
  gh release create "$GITHUB_REF_NAME" release-assets/* \
    --title "AgentForge Desktop $GITHUB_REF_NAME" --generate-notes --verify-tag
fi
```

这个分支设计支持「同一个 tag 覆盖重发」：只要 Release 已存在，重复运行会把新资产追加/覆盖到同一 Release。

---

## 4. 快捷命令

### 4.1 最常用：一键发布（首次）

在 `AgentForge-Desktop` 仓库根目录执行：

```bash
# 1) 确认分支已推送且工作区干净
git status
git push origin "$(git branch --show-current)"

# 2) 打 tag 并推送（一条命令完成发布触发）
VER=1.0.0
git tag -a "v$VER" -m "AgentForge Desktop v$VER" && git push origin "v$VER"
```

推送 tag 后即触发 Actions，无需再操作 GitHub 页面。

### 4.2 覆盖重发：tag 已存在且指向旧提交

当需要修正构建（例如升级依赖、修 CI 脚本）后重新发同一版本：

```bash
VER=1.0.0
git tag -d "v$VER"                                  # 删除本地 tag
git tag -a "v$VER" -m "AgentForge Desktop v$VER"    # 重新指向当前 HEAD
git push origin ":refs/tags/v$VER"                  # 删除远端 tag
git push origin "v$VER"                             # 重新推送，触发新运行
# 或一步强制覆盖：
# git push origin "v$VER" --force
```

> 覆盖已发布 tag 会改变该版本的指向。遵循 semver 更推荐发新版本号，仅在发布流程修复且同版本尚未被用户依赖时才覆盖。

### 4.3 推荐：把一键发布封装成 shell 函数

在本机 `~/.zshrc`（或 `~/.bashrc`）加入：

```bash
# 用法: release <version> [--force]
release() {
  local ver="$1"; local force="$2"
  [ -z "$ver" ] && { echo "usage: release <version> [--force]"; return 1; }
  local tag="v$ver"
  git status --porcelain | grep -q . && { echo "工作区不干净，请先提交"; return 1; }
  git push origin "$(git branch --show-current)" || return 1
  if git rev-parse "$tag" >/dev/null 2>&1; then
    if [ "$force" != "--force" ]; then
      echo "本地已存在 $tag，如确认覆盖请加 --force"; return 1
    fi
    git tag -d "$tag"
  fi
  git tag -a "$tag" -m "AgentForge Desktop $tag" || return 1
  git push origin "$tag" --force
  echo "已触发发布: $tag"
  gh run list --limit 1
}
```

之后一键：

```bash
release 1.0.1          # 首次发布
release 1.0.1 --force  # 覆盖重发
```

### 4.4 查看与校验

```bash
# 最近运行
gh run list --repo agentforge-tech/AgentForge-Desktop --limit 5

# 查看某次运行各 job 状态
gh run view <run-id> --repo agentforge-tech/AgentForge-Desktop \
  --json jobs --jq '.jobs[] | "\(.name): \(.status) \(.conclusion)"'

# 校验 Release 与资产
gh release view v1.0.0 --repo agentforge-tech/AgentForge-Desktop \
  --json tagName,isDraft,isPrerelease,assets \
  --jq '{tag:.tagName, draft:.isDraft, assets:[.assets[].name]}'

# 失败时看日志
gh run view <run-id> --repo agentforge-tech/AgentForge-Desktop --log-failed
```

### 4.5 本地预演（不触发 CI，仅本机打包）

正式打 tag 前可先本地验证单平台产物：

```bash
cd agentforge-desktop-ui
node scripts/package/set-release-version.mjs v1.0.0   # 临时改 package.json
npm run package:mac-arm64                              # 或 package:mac-x64 / package:win-x64
node scripts/verify/verify-mac-package.mjs mac-arm64
# 验证完成后恢复 package.json 版本（避免把 1.0.0 提交进主干）
git checkout -- agentforge-desktop-ui/package.json
```

---

## 5. 常见问题与排障

### 5.1 Windows job 秒退、exit 1 且无 Maven 输出

原因：Node 20 在 Windows 上 `spawnSync('mvn.cmd', ...)` 不加 shell 会抛 `EINVAL`，导致 Maven 根本没执行。
修复：`build-server.mjs` / `maven.mjs` 通过 `spawnCommand` 用 `cmd.exe /d /s /c` 调用 `.cmd`（见 `scripts/lib/exec.mjs`）。

### 5.2 旧工作流 Windows 报「路径过长 / unable to create file」

原因：旧流程会检出整个 `agentforge-tech/AgentForge` 源码，Windows 路径长度限制触发失败。
修复：改为只从 Maven Central 拉取发布版框架构件（当前 `1.0.4`），不再在 CI 检出框架源码。

### 5.3 Release 没有生成，但三端里只有一个失败

`release` job 依赖 `needs: package`，任何平台失败都会跳过发布。先在 Actions 里定位失败 job 并修复，再重跑（或覆盖 tag 重发）。

### 5.4 Assets 里有 zip / blockmap 吗？

没有。上传步骤只匹配 `*-mac-apple-silicon-arm64.dmg`、`*-mac-intel-x64.dmg`、`*-win-x64.exe`。electron-builder 额外产生的 `.zip`、`.blockmap` 不会进入 Release。

### 5.5 Assets 文件名是点不是空格

GitHub artifact 传输会把文件名中的空格替换成 `.`，属正常现象。下游下载/校验请按实际名称（`AgentForge.Desktop-...`）匹配。

### 5.6 `gh` 本地登录失效

CI 不依赖本地 `gh`。本地排障若 `gh auth status` 显示 token 失效，重新 `gh auth login`；Git 推送即使走 SSH 也与 `gh` 登录状态无关。

### 5.7 macOS 安装包提示“无法验证开发者”

当前 macOS 包为临时签名，未做 Apple 公证。出现 Gatekeeper 拦截属预期，可在「系统设置 → 隐私与安全性」放行，或后续接入 Developer ID 签名 + notarize。

### 5.8 `set-release-version` 报 tag 不合法

tag 必须形如 `v1.2.3`。`v1.2`、`release-1.2.3` 都会抛错。发版前统一用 `vX.Y.Z`。

---

## 6. 安全与最佳实践

- **单一事实来源**：版本只由 tag 派生，禁止手工改 `package.json` 版本后提交发版。
- **先分支后 tag**：先把代码与工作流提交并推送到分支，再打 tag；确保 tag 指向含最新 `release.yml` 的提交。
- **谨慎覆盖 tag**：已发布版本尽量用新版本号；确需覆盖时通知使用者，且确认未形成外部依赖。
- **最小权限**：`package` job 仅 `contents: read`，只有 `release` job 提升为 `contents: write`。
- **可复现**：后端依赖固定到发布版 `1.0.4`（非 SNAPSHOT），避免同一版本重跑时依赖漂移。
- **发布前本地预演**：至少跑一次单平台 `package:*` + 校验脚本，降低 CI 反复失败成本。

---

## 7. 端到端检查清单

- [ ] 工作区干净，分支已推送
- [ ] `.github/workflows/release.yml` 已在目标提交中
- [ ] `agentforge-desktop-server/pom.xml` 的 `agentforge.version` 为发布版（非 SNAPSHOT）
- [ ] tag 符合 `vX.Y.Z`
- [ ] `git push origin vX.Y.Z` 后 Actions 三个 package job 全部成功
- [ ] `Publish Release Assets` 成功
- [ ] `gh release view` 显示 3 个资产（dmg×2 + exe×1）
- [ ] Release 非 draft、非 prerelease
