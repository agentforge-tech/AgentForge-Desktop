# 快捷构建与部署

## 脚本说明

| 脚本                | 功能 |
|-------------------| --- |
| `build.sh`        | 编译、打包前端和后端 |
| `push.sh`         | 推送产物并启动后端服务 |
| `deploy_init.sh`  | 首次初始化远端目录、配置和服务脚本 |
| `deploy.sh`       | 一键完成构建、推送和启动 |
| `setup-ssh.sh`    | 配置 SSH 免密登录 |
| `upgrade-sql.sh`  | 按顺序执行尚未升级的增量 SQL |

后端采用拆包部署，业务 JAR 位于 `business/`，第三方依赖位于 `lib/`；前端静态文件部署到 `conf/static/`，由后端直接提供访问。

## 首次部署

```bash
cd bin/quick
cp deploy.conf.example deploy.conf
# 按需修改 deploy.conf
./setup-ssh.sh
./deploy_init.sh
./deploy.sh
```

脚本使用 SSH 登录，不保存服务器密码。推荐预先配置 SSH Key；未配置时，SSH 会提示输入密码。

## 日常使用

进入快捷部署目录：

```bash
cd bin/quick
```

### 常用命令速查

```bash
# 完整流程：打包全部 → 推送全部 → 启动后端
# push.sh 推送后端后会自动启动服务，因此通常不需要再执行一次 restart
./build.sh && ./push.sh

# 完整流程：打包全部 → 推送全部 → 显式重启服务
# 适用于希望在部署流程末尾统一再重启一次的场景
./build.sh && ./push.sh && ./push.sh -r

# 一键完成：构建前后端 → 推送前后端 → 启动后端
./deploy.sh

# 1、前后端按模块部署
# 仅打包前端 → 仅部署前端（重新部署前端最快方式，不重启后端）
./build.sh -f && ./push.sh -f

# 仅打包后端 → 仅部署后端 business + lib → 自动启动后端
./build.sh -b && ./push.sh -b

# 一键构建并部署前端
./deploy.sh -f

# 一键构建并部署后端 business + lib
./deploy.sh -b

# 2、数据库增量升级
# 先预览待执行 SQL，不连接数据库、不修改远端 SQL 文件
./upgrade-sql.sh --dry-run

# 正式执行尚未归档的增量 SQL
./upgrade-sql.sh

# 3、部署升级场景
# 前后端全量部署 → 检查增量 SQL → 执行增量 SQL → 重启后端
./build.sh && ./push.sh && ./upgrade-sql.sh --dry-run && ./upgrade-sql.sh && ./push.sh -r

# 后端快速部署 → 检查增量 SQL → 执行增量 SQL → 重启后端
./build.sh -b && ./push.sh -b && ./upgrade-sql.sh --dry-run && ./upgrade-sql.sh && ./push.sh -r

# 前端快速部署（不执行 SQL、不重启后端）
./build.sh -f && ./push.sh -f

# 4、服务操作
# 仅重启远端后端服务，不重新构建或推送文件
./push.sh -r

# 5、首次部署
# 配置免密 SSH → 初始化远端目录和服务脚本 → 全量构建部署
./setup-ssh.sh && ./deploy_init.sh && ./deploy.sh

# 6、查看帮助
./build.sh -h
./push.sh -h
./deploy.sh -h
./upgrade-sql.sh -h

# 7、分步执行
./build.sh       # 打包前端和后端
./push.sh        # 推送已有前后端产物，并启动后端
./push.sh -r     # 只重启后端
```

当前脚本不包含 AgentX 中的 skills 打包、`push.sh -s`、`push.sh -ba`、镜像构建或镜像推送能力。后端的 `push.sh -b` 已同时部署 `business/` 和 `lib/`，无需额外的 `-ba` 参数。

### 一键部署前端

```bash
./deploy.sh -f
```

### 一键部署后端

```bash
./deploy.sh -b
```

### 一键部署全部

```bash
./deploy.sh
```

以上命令均会自动完成对应模块的编译、打包和推送；部署后端时会自动启动服务。

### 分步执行

```bash
# 打包全部
./build.sh

# 推送全部并启动后端
./push.sh

# 仅重启后端
./push.sh -r
```

## 远端目录

```text
/opt/server/agentforge-desktop-backend/
├── bin/agentforge-desktop-backend-server.sh
├── business/
├── lib/
├── conf/
│   ├── application.yaml
│   ├── logback.xml
│   └── static/
├── logs/
├── run/
└── backup/
```

部署地址、SSH 端口、应用端口和部署目录统一在 `deploy.conf` 中配置；`SERVICE_PORT` 会作为 Spring Boot 的 `SERVER_PORT` 环境变量生效。

## 数据库升级

增量 SQL 的目录、命名、执行和归档方式统一参考 AgentX。所有增量文件纳入 Git 管理，发布脚本只在服务器保存执行记录，不移动或删除仓库中的源文件。

### 目录约定

```text
sql/increment/
├── 1.1/
│   ├── 20260913093000_v1.1.x.sql
│   └── 20260914110000_v1.1.x.sql
└── 1.2/
    └── 20261001100000_v1.2.x.sql
```

`sql/increment` 只允许存放版本目录和实际 SQL 文件，不放 README、执行日志、临时文件或本机执行记录。说明统一维护在本文档。

### 文件命名

```text
<yyyyMMddHHmmss>_v<版本>.x.sql
```

示例：`sql/increment/1.3/20260913093000_v1.3.x.sql`。

- 时间戳固定使用 14 位，避免同一版本内的执行顺序产生歧义。
- 版本目录和文件名中的版本应保持一致。
- 已经发布或执行过的文件禁止改名、移动或修改内容；修复必须新增一个时间戳更晚的 SQL。
- 同一秒内不要创建多个文件。确实需要拆分时，应使用不同时间戳明确执行先后。
- 脚本使用完整相对路径排序。版本目录也参与排序，因此不要依赖跨版本目录的时间戳决定先后；一次发布应把相互依赖的 SQL 放在同一个版本目录中。

### SQL 编写要求

每个文件应做到目标单一、顺序明确、能够在目标环境独立执行。推荐在文件头写明变更目的、影响范围和回退方案：

```sql
-- 目的：为 demo 表增加状态字段
-- 影响：存量记录默认状态为 0
-- 回退：确认业务不再读取该字段后执行 ALTER TABLE demo DROP COLUMN status

ALTER TABLE demo
    ADD COLUMN status TINYINT NOT NULL DEFAULT 0 COMMENT '状态：0-禁用，1-启用';
```

编写时遵守以下规则：

1. 明确指定库对象，不使用依赖客户端当前状态的模糊写法。
2. 字符集统一使用 `utf8mb4`；新增表必须明确主键、必要索引、字段默认值和注释。
3. 大表 DDL、全表更新、数据回填和索引重建必须先评估锁表时间、磁盘空间及业务影响，并安排维护窗口。
4. 数据修复语句先用同条件的 `SELECT` 核对影响行数，再编写 `UPDATE` 或 `DELETE`。
5. 避免把不可重复执行的临时测试语句、调试查询、账号密码或环境专属数据提交到增量目录。
6. 不要假设整个文件一定能由事务完整回滚。MySQL 的许多 DDL 会隐式提交，正式执行前必须确认已有可用备份。
7. 生产变更一旦成功归档，后续只能追加修复 SQL，不能覆盖历史文件来“重跑”。

### 数据库配置

数据库连接由本地且不提交 Git 的 `bin/quick/deploy.conf` 提供：

```bash
DB_HOST="127.0.0.1"
DB_PORT="3306"
DB_USER="root"
DB_PASSWORD="实际数据库密码"
DB_NAME="agentforge-desktop-manage"
```

这里的 `DB_HOST` 是从部署服务器访问数据库时使用的地址。数据库和应用在同一台服务器时通常是 `127.0.0.1`；数据库位于其他机器或容器时，应填写部署服务器能够访问的地址。`DB_NAME` 只允许字母、数字、下划线和连字符。

`deploy.conf` 已加入 `.gitignore`，建议权限设为仅当前用户可读写：

```bash
chmod 600 deploy.conf
```

脚本执行期间会在远端创建权限为 `600` 的临时 MySQL 客户端配置，流程结束时自动清理，从而避免把数据库密码直接放进 `mysql` 命令行参数。

### 发布前检查

每次发布必须先执行 dry-run：

```bash
cd bin/quick
./upgrade-sql.sh --dry-run
```

dry-run 会连接部署服务器读取历史归档，只列出尚未执行的 SQL，不连接数据库，也不创建或修改远端 SQL 文件。重点检查：

- 待执行文件数量是否与本次发布预期一致；
- 版本目录和文件名是否正确；
- 输出顺序是否符合表结构、数据迁移和索引变更之间的依赖；
- 已经发布过的历史文件是否被正确跳过；
- 是否混入了本次版本之外的 SQL。

如果输出不符合预期，停止发布，先调整仓库文件或核对服务器归档，不能直接正式执行。

### 正式执行

确认数据库已备份且 dry-run 输出无误后执行：

```bash
./upgrade-sql.sh
```

执行流程如下：

1. 扫描 `sql/increment/**/*.sql`，按完整相对路径排序。
2. 检查服务器 `$SERVER_DEPLOY_DIR/sql/` 下是否已有同相对路径的归档文件。
3. 跳过已归档文件，仅处理新的增量 SQL。
4. 将当前 SQL 上传到 `$SERVER_DEPLOY_DIR/upgrade/sql/` 临时工作目录。
5. 在部署服务器上通过 `mysql` 客户端连接目标数据库并执行该文件。
6. 执行成功后，将临时文件移动到 `$SERVER_DEPLOY_DIR/sql/<版本>/` 作为历史记录。
7. 任一文件失败后立即停止，不继续执行后续 SQL。

本地文件与远端记录的对应关系示例：

```text
本地：sql/increment/1.3/20260913093000_v1.3.x.sql
远端：/opt/server/agentforge-desktop-backend/sql/1.3/20260913093000_v1.3.x.sql
```

### 重复执行与判重

判重键是 SQL 相对于 `sql/increment` 的完整路径，而不是单独的文件名。例如下面两个文件会被视为两条不同的升级记录：

```text
1.2/20260913093000_v1.2.x.sql
1.3/20260913093000_v1.3.x.sql
```

正常情况下重复运行脚本会跳过已成功归档的文件。不要手工删除远端归档来强制重跑：SQL 可能已经修改了结构或数据，直接重跑可能导致重复列、重复数据或数据破坏。确需补救时，新增修复 SQL，并让新文件名排在原文件之后。

### 失败处理

执行失败时，脚本会立即退出，并把失败的工作文件保留在：

```text
$SERVER_DEPLOY_DIR/upgrade/sql/
```

排查步骤：

1. 记录失败文件名和 MySQL 返回的错误。
2. 检查该文件在失败前是否已经产生部分变更，尤其是包含 DDL 时。
3. 对照数据库实际状态确认应该继续、补偿还是回退；不要未经核对就重复执行。
4. 在仓库中新建时间戳更晚的修复 SQL，或在确认原文件完全未生效且尚未归档时修正原文件。
5. 再次运行 `./upgrade-sql.sh --dry-run` 核对列表，然后正式执行。

远端常用检查命令：

```bash
# 查看已归档记录
find /opt/server/agentforge-desktop-backend/sql -type f -name '*.sql' | sort

# 查看失败后保留的工作文件
find /opt/server/agentforge-desktop-backend/upgrade/sql -type f | sort
```

### 新版本维护清单

- [ ] 创建本次版本目录，或复用仍在开发中的当前版本目录。
- [ ] 使用 14 位时间戳命名新增 SQL，确认版本号一致。
- [ ] 评审 SQL 的正确性、影响行数、索引、锁表风险和回退方案。
- [ ] 确认测试环境已执行并验证业务功能。
- [ ] 正式发布前完成数据库备份。
- [ ] 执行 `./upgrade-sql.sh --dry-run` 并人工核对数量与顺序。
- [ ] 执行 `./upgrade-sql.sh`，确认所有文件执行并归档成功。
- [ ] 再次执行 dry-run，确认数据库升级状态为最新。
- [ ] 验证应用启动日志、核心接口和受影响业务功能。
