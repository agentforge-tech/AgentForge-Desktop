# 本机增量 SQL 升级

该目录中的脚本直接操作当前机器，不通过 SSH。数据库连接配置读取 `bin/local/deploy.conf`。

## 使用

首次使用先创建配置：

```bash
cd agentforge-desktop-backend
cp bin/local/deploy.conf.example bin/local/deploy.conf
# 编辑 deploy.conf：填写 DB_PASSWORD，其余按需调整
```

先确认待执行文件（不连接数据库）：

```bash
./bin/local/upgrate-sql.sh --dry-run
```

正式执行：

```bash
./bin/local/upgrate-sql.sh
```

## 说明

- 脚本从 `sql/increment/**/*.sql` 按文件名顺序读取增量 SQL，在当前机器直连 MySQL 执行。
- 执行成功后，将文件副本归档到 `sql/local/`（按文件名扁平存放，不再保留版本子目录）：

```text
sql/increment/1.0/20261210140000_user_model_credit.sql
  -> sql/local/20261210140000_user_model_credit.sql
```

约定与注意：

- `sql/local/` 保存本机执行记录，已整体加入 `.gitignore`；脚本不会移动或删除 Git 管理的 `sql/increment` 源文件。
- 增量 SQL 文件名须全局唯一（时间戳前缀），重名会被脚本直接拒绝。
- 已在 `sql/local/` 存在同名文件的 SQL 会被跳过；数据库为存量库时，可手动将已执行过的 SQL 拷贝至 `sql/local/` 建档。
- 数据库需先手动创建：`CREATE DATABASE agentforge-desktop DEFAULT CHARACTER SET utf8mb4;`。
- MySQL DDL 可能隐式提交，执行前请确认已有可用备份。

使用其他数据库配置文件：

```bash
LOCAL_UPGRADE_CONFIG=/path/to/other.conf ./bin/local/upgrate-sql.sh --dry-run
```

## 与远程部署脚本的区别

- `bin/local/upgrate-sql.sh`：当前机器直接连 MySQL 执行增量 SQL，成功记录到 `sql/local/`。
- `bin/quick/upgrade-sql.sh`：通过 SSH 在远端服务器执行，记录到远端部署目录。
