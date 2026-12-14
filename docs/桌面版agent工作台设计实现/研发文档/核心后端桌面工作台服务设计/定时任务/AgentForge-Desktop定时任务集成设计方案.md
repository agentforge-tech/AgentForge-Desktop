# AgentForge-Desktop 定时任务集成设计方案

> 对应仓库：`AgentForge-Desktop`、`AgentForge`（`agentforge-service-schedule`）、`agentx-platform-desktop-ui`（UI/交互参考）
> 涉及模块：
> - 后端（新增）：`agentforge-desktop-server` 依赖 `agentforge-service-schedule-sqlite-spring-boot-starter`；新增 `DesktopScheduleJobRunner`、`ScheduledAgentRunService`、调度运行参数与启动补偿配置
> - 后端（改动）：`AgentForgeDesktopServerApplication`、`application.yml`、`DesktopDataSourceConfig`/MyBatis、`DesktopSchemaMigrator` 增量脚本、`DesktopPermissionModule`/`AgentRuntimeService`（headless 运行）
> - 前端（新增）：`src/api/schedule.js`、`src/components/ScheduledTaskDialog.vue`、`src/components/QuartzCronBuilder.vue`
> - 前端（改动）：`src/pages/workbench/ChatWorkbench.vue`（入口）、`src/api/client.js`（响应码兼容）
> 版本：v1.2 · 2026-12-14
> 实现状态：**已实现（P0 + Agent Tool + 会话渠道 + task_conf/模型工作空间 + 系统代理适配；单测与接口 E2E 通过）**

**一句话结论**：直接复用 `agentforge-service-schedule`（SQLite 方言）作为调度内核，桌面后端只补三件事——**① SQLite 建表与 Mapper 装载；② 一个「阻塞式」`DesktopScheduleJobRunner` 把到点实例交给本地 Agent 执行并等待终态；③ 启动补偿以适配桌面端「应用不常驻」的生命周期**；前端按 agentx 的 `SandboxScheduleTaskDialog + QuartzCronBuilder` 移植，保持列表单卡、当天/明天生效、冻结恢复、运行记录、查看结果、重跑的一致交互。调度内核、实例生成、CAS 抢占、队列、状态流转全部不重写。

---

# 一、背景

## 1.1 现状

AgentForge-Desktop 是「Electron 外壳 + Vue2 渲染层 + 内嵌 Spring Boot(Java 8) 本地后端 + 打包 JRE8」的本地工作台：

- 后端进程由 Electron 主进程拉起，随应用启停；数据落在 `~/.agentforge-desktop/data/agentforge-desktop.db`（SQLite，单连接、WAL）。
- 渲染层与后端通过 `127.0.0.1:<随机端口>` 的 HTTP + SSE 通信，鉴权头 `X-AgentForge-Desktop-Token`。
- 当前的三个「任务」概念都不是调度：
  - **任务看板**（`TaskBoardController`）：对 `ai_agent_session.status` 的只读状态视图；
  - **任务计划 Todo**（`todoplan` 工具）：单次运行内的模型计划；
  - **任务完成提醒**：Dock/任务栏闪烁。
- 后端 **没有** `@EnableScheduling`、没有 Quartz、没有 cron，任何「定时执行 Agent」能力均为空白。

同时，`agentforge-service-schedule` 已经提供了一套**可被桌面后端直接复用**的周期调度能力（含 MySQL/SQLite 两套 Mapper XML、自动装配、单用户默认权限适配），且其核心模块均按 **Java 8** 目标编译（仅可选的 `-agent-tool` 子模块为 Java 17，本方案不启用）。因此本方案定位为**「集成」而非「自研」**。

## 1.2 目标

| 目标 | 说明 |
| --- | --- |
| 复用调度内核 | 任务配置、实例生成、到期扫描、CAS 抢占、按 `aid` 队列、状态流转、恢复、重跑全部用公共模块 |
| 对齐 agentx 交互 | 列表单卡 + 新建/编辑弹窗（当天/明天生效、分钟/小时/天/周/月周期）+ 冻结/恢复 + 删除 + 运行记录 + 查看结果 + 重跑 |
| 真正跑通本地 Agent | 到点后由本地 Agent 无人工执行 `pointDesc`，结果、会话 ID、状态落 `schedule_job_expand` |
| 适配桌面生命周期 | 应用关闭期间不执行；重启后按策略补齐/恢复，避免「静默丢任务」或「启动即风暴」 |
| 不改调度模块 | 平台与桌面的差异只在 Runner、数据库方言与少量宿主适配器 |

## 1.3 非目标（v1 不做）

| 不做 | 原因 |
| --- | --- |
| 应用关闭时后台常驻调度 | 桌面端进程随 Electron 启停；v1 明确「仅应用运行期间调度」 |
| 多用户/协作者权限 | 桌面为单用户；使用模块默认 `ScheduleAccessControl`（userId 固定 `1`） |
| 调度 Agent Tool（模型自建定时任务） | `-agent-tool` 子模块为 Java 17，与 JRE8 不兼容；后续若升级 JRE 再接入 |
| 任务队列可视化（`schedule_job_queue`） | 模块未把 `ScheduleJobQueueController` 纳入自动装配；v1 仅做实例历史 |
| 跨 Agent 聚合定时任务 | 与看板一致，按 `aid` 隔离 |

---

# 二、调研分析

## 2.1 三套「任务」概念辨析（避免混淆）

| 概念 | 载体 | 是否调度 | 与定时任务关系 |
| --- | --- | --- | --- |
| 任务看板 | `ai_agent_session.status` | 否 | 定时执行产生的会话会出现在看板中 |
| 任务计划 Todo | 单次运行的 `todoplan` 事件 | 否 | 定时任务每一轮执行内部可能再次产生 Todo |
| 任务完成提醒 | 前端 Dock 闪烁 | 否 | 可复用为「定时任务执行完成」提醒 |
| **定时任务（本方案）** | `ai_agent_task_shade` / `schedule_*` | **是** | 新增：按 cron 触发本地 Agent |

## 2.2 agentx 定时任务 UI / 交互（移植基准）

参考仓库为 Vue2 + Element UI（与本项目前端同栈，可直接移植）：

| 能力 | agentx 实现要点 | 移植结论 |
| --- | --- | --- |
| 入口 | `SandboxConsole` 左侧「定时任务」入口 + 数量徽标 | 改为 `ChatWorkbench` 工具栏入口 + 数量徽标 |
| 列表 | `el-dialog` 顶部工具条 + 卡片列表（名称/描述/周期文案/下次执行/冻结徽标）+ 分页 | 直接复用 |
| 新建/编辑 | 680px 弹窗，字段：任务名称(≤100)、目标描述 Prompt(≤10000)、生效配置 | 直接复用 |
| 生效配置 | `QuartzCronBuilder`：当天/明天生效 + 分钟/小时/天/周/月 + 生成 6 位 Quartz cron | 组件原样移植 |
| 保存语义 | 确认 = upsert + 设置冻结位 + submit（无草稿态，立即生效） | 保留 |
| 冻结/恢复 | `updateSubmittedScheduleType` 切换 `scheduleType`，确认后刷新 | 保留 |
| 删除 | 二次确认「当天未执行的安排取消、历史保留」 | 保留 |
| 运行记录 | 先按 `taskId` 找到已提交任务 id，再分页查实例；支持时间范围 | 保留 |
| 查看结果 | `getJobLogInfo` 取文本，尝试 JSON 解析 `{sessionId,res}`，`res` 按 Markdown 渲染 | 保留（复用 `markdown-it`） |
| 重跑 | `rerunScheduleJob({id})` | 保留 |
| 状态徽标 | 前端硬编码状态映射 | 需按本模块 `JobStatusEnum` 重排（见 §5.6） |

> agentx 桌面端**没有任何本地 cron**，调度全在后端 `/api/schedule/*`；本方案的接口契约与之同源，可最大程度复用其前端逻辑。

## 2.3 `agentforge-service-schedule` 能力与边界（复用内核）

核心执行链路（模块已实现，无需重写）：

```text
任务配置(ai_agent_task_shade)
  → 提交周期任务(schedule_task_shade)
  → 生成 schedule_job 实例
  → @Scheduled 扫描到期实例（cyc_time 区间）
  → CAS 抢占（WAIT_SUBMIT→…→RUNNING）
  → 按 aid 进入 JobDealer 队列
  → ScheduleJobRunner 执行宿主任务   ← 仅此处由桌面实现
  → 轮询执行状态
  → 更新实例状态 + schedule_job_expand 日志
```

关键事实：

- **不是 Quartz 触发器**，而是「**物化实例 + 轮询分发**」：`CronExpression.parse(conf)` 在提交/日构建时把未来的每个触发点写成一条 `schedule_job`（`cyc_time=yyyyMMddHHmmss`），再由 `ScheduleJobDispatchTask`（`@Scheduled(fixedDelay=agent.schedule.dispatch-fixed-delay-ms)`）扫描 `cyc_time ∈ [now-3天, now]` 的 `WAIT_SUBMIT` 实例。
- **每日构建**：`ScheduleJobBuildTask` `@Scheduled(cron="0 0 22 * * ?")` 生成次日实例；提交时 `buildImmediateInstances` 生成当天剩余实例。
- **启动恢复**：`ScheduleJobRecoverTask`（`ApplicationRunner`）恢复 `schedule_job_queue` 中的 DB/INQUEUE/NORESOURCE/SUBMITTED，并补扫 `WAIT_SUBMIT/SUBMITTING 且 cyc_time<=now` 的实例重新入队。
- **Runner 是唯一必接扩展点**：

```java
public interface ScheduleJobRunner {
    boolean supports(Integer taskType);
    ScheduleJobRunResultVo run(JobClient jobClient) throws Exception;
}
```

`JobClient` 携带 `jobId/taskId/taskType/aid/userId/cycTime/taskConf(JSON)/applicationId`；`taskConf` 对 Agent 类型为 `{aid, pointDesc}`。Runner 抛异常或返回非 `SUCCESS` 即被模块统一记为运行失败。

- 任务/实例表：`ai_agent_task_shade`、`schedule_task_shade`、`schedule_job`、`schedule_job_expand`、`schedule_job_build_trigger`、`schedule_job_queue`（SQLite 脚本见 §4.3）。

## 2.4 桌面运行环境约束（必须正视）

| 约束 | 事实 | 对设计的影响 |
| --- | --- | --- |
| 运行时 Java 8 | 打包脚本强制 JRE8（`scripts/lib/java.mjs#isJava8`） | 可用 `-sqlite-starter` 内核；**不启用** Java17 的 `-agent-tool` |
| Spring Boot 2.7.18 | 与调度模块 `spring-boot.version` 一致 | 模块 `@AutoConfiguration` + `AutoConfiguration.imports` 可直接生效 |
| MyBatis | 桌面现有 DAO 均为**注解 Mapper**，无 XML | 调度模块为 **XML Mapper**，SDK 的 SQLite XML 在 `sqlliteMapper/schedule/*.xml`，**不在默认 `mapper/**` 下**，必须显式配置 `mapper-locations` |
| 响应码 | 桌面 `ApiResponse.ok` = `code 0`；`client.js` 仅认 `0` | 调度模块 `ResponseResult.success` = `code 200`，**前端必须兼容 200**（见 §5.7） |
| 单用户 | 桌面 `create_user_id=1` | 用模块默认 `ScheduleAccessControl`（userId `1`，允许全部） |
| 进程生命周期 | 仅在应用运行时存活 | 需启动补偿 + 明确「关闭期间不执行 / 重启补齐」语义（见 §4.6） |
| HITL | `ask_user` 与高风险审批会把会话停在 `WAITING_HITL(8)` | 无人值守运行必须 headless（BYPASS + 关闭 ask_user），否则会长期挂起（见 §4.4） |
| Runner 语义 | 模块按 `run()` **同步返回**判定实例成功/失败 | 桌面 `ChatTaskService.submit` 是**异步**的，Runner 必须**阻塞到终态**再返回（见 §4.4） |

## 2.5 关键集成风险与结论

| 风险 | 结论 |
| --- | --- |
| 直接调 `submit` 立即返回 → 实例被误判成功 | Runner 内**轮询 AI 消息终态**后再返回 `ScheduleJobRunResultVo` |
| HITL 挂起 | headless 运行（BYPASS + 关闭 ask_user）+ 运行超时兜底 |
| 响应码 200 被前端当错误 | `client.js` 成功码放宽为 `{0,200}` |
| Mapper XML 未加载导致 `BindingException` | `mybatis.mapper-locations: classpath*:sqlliteMapper/schedule/*.xml` |
| 应用关闭错过触发 / 22:00 未生成次日实例 | 启动补偿：生成今日/次日实例 + 依赖模块恢复/断点补发 |
| 模块版本未发布 | 桌面需依赖 `1.0.2-SNAPSHOT` 构建产物（见 §4.1） |

---

# 三、总体设计

## 3.1 分层架构

```text
┌──────────────────────────────────────────────────────────────┐
│ Electron 主进程（起进程/端口/token/JRE8）                        │
└───────────────┬──────────────────────────────────────────────┘
                │ HTTP + SSE (127.0.0.1)  X-AgentForge-Desktop-Token
┌───────────────▼──────────────────────────────────────────────┐
│ Vue2 渲染层                                                     │
│   ChatWorkbench ──入口/角标──► ScheduledTaskDialog              │
│        │                         ├─ QuartzCronBuilder           │
│        └─ src/api/schedule.js ──► /api/schedule/* (code 200)    │
└───────────────┬──────────────────────────────────────────────┘
                │ 本地 HTTP
┌───────────────▼──────────────────────────────────────────────┐
│ agentforge-desktop-server (Spring Boot 2.7.18 / Java 8)        │
│  ├─ DesktopTokenFilter（全局鉴权，覆盖 /api/schedule/*）         │
│  ├─ [复用] ScheduleRuntimeAutoConfiguration                    │
│  │      · 6 张表 Mapper(XML) · Controller · @Scheduled 任务     │
│  │      · JobManager/JobDealer/ClientProxy/StatusDealer         │
│  ├─ [新增] DesktopScheduleJobRunner（阻塞式执行本地 Agent）       │
│  ├─ [新增] ScheduledAgentRunService（submit+轮询终态+取结果）    │
│  ├─ [新增] DesktopScheduleRuntimeProperties（覆盖默认参数）      │
│  ├─ [新增] DesktopScheduleStartupRunner（启动补偿）             │
│  └─ [复用] ChatTaskService / AgentRuntimeService / SQLite 会话  │
└───────────────┬──────────────────────────────────────────────┘
                │ SQLite (WAL, 单连接)
      ~/.agentforge-desktop/data/agentforge-desktop.db
```

## 3.2 执行链路（本方案视角）

```text
① 前端「新建任务」→ upsert(草稿) → submit → 模块生成 schedule_job(WAIT_SUBMIT)
② @Scheduled 到期扫描 → CAS → 队列 → ClientProxy 派发
③ ClientProxy 调 DesktopScheduleJobRunner.run(JobClient)
④ Runner → ScheduledAgentRunService.runBlocking(aid, pointDesc, sessionId)
      · ChatTaskService.submit({aid, message=pointDesc, sessionId, mode=BYPASS})
      · 轮询 ai_agent_session_message.status 至终态
      · 取 message.content 作为结果
⑤ 返回 ScheduleJobRunResultVo{res=结果, sessionId=会话, state=SUCCESS/FAILED}
⑥ 模块写 schedule_job 终态 + schedule_job_expand(log_info=JSON{sessionId,res})
⑦ 前端「运行记录」看实例，「查看结果」读 log_info 渲染 Markdown
```

## 3.3 数据模型

**复用模块 6 张表（不新增业务表）**，运行产物复用桌面的会话/消息表：

| 表 | 归属 | 作用 |
| --- | --- | --- |
| `ai_agent_task_shade` | 调度模块 | 编辑态任务（`task_name`、`task_conf`、`schedule_conf`、`schedule_type`、`is_commit`；已去 `point_desc`） |
| `schedule_task_shade` | 调度模块 | 已提交周期任务（`task_id` 指回草稿，`task_conf={aid,pointDesc,modelId?,workspaceId?}`） |
| `schedule_job` | 调度模块 | 每条待执行实例（`cyc_time`、`status`、`application_id`） |
| `schedule_job_expand` | 调度模块 | 运行结果（`log_info=JSON{sessionId,res}`） |
| `schedule_job_build_trigger` | 调度模块 | 日构建幂等记录 |
| `schedule_job_queue` | 调度模块 | 内存队列的 DB 影子 |
| `ai_agent_session` / `ai_agent_session_message` | 桌面既有 | 定时执行产生的会话与结果内容（`message.content`） |

> 会话归属：定时任务执行写入 `ai_agent_session`（`aid` 相同），因此也会出现在任务看板与左栏会话列表中，形成「定时执行 → 可进入会话回放」的闭环。

## 3.4 关键决策

| 决策点 | 选择 | 取舍 |
| --- | --- | --- |
| 调度实现 | 复用 `agentforge-service-schedule`（SQLite） | 不重写内核；代价是需适配 MyBatis XML 与响应码 |
| 执行器 | 阻塞式 Runner（轮询终态） | 与模块「同步结果」语义对齐；占用运行线程（桌面任务量小，可接受） |
| 无人值守 | headless：BYPASS + 关闭 ask_user | 避免长期挂起；代价是定时运行不做人工审批 |
| 会话策略 | 每任务一个稳定 sessionId（`sched-<taskId>`）+ 任务级串行锁 | 历史集中、不刷屏；不同任务可并行 |
| 关闭期间 | 不执行；重启后按「近 3 天断点补发 + 生成今日/次日实例」补齐 | 明确语义，避免静默丢失，也避免无界风暴 |
| 前端 | 移植 agentx 组件 | 交互一致；仅重排状态徽标映射 |

---

# 四、后端集成实现规划

## 4.1 依赖与版本

桌面后端新增依赖（版本与调度模块 reactor 对齐；该模块当前 `revision` 解析为 `1.0.4`）：

```xml
<!-- agentforge-desktop-server/pom.xml -->
<properties>
    <agentforge-schedule.version>1.0.4</agentforge-schedule.version>
</properties>

<dependency>
    <groupId>cloud.changlu.agentforge</groupId>
    <artifactId>agentforge-service-schedule-sqlite-spring-boot-starter</artifactId>
    <version>${agentforge-schedule.version}</version>
</dependency>
```

要点：

- 只引入 **SQLite starter**，**禁止**同时引入 MySQL starter（自动配置会检测双方言并终止启动）。
- `sqlite-jdbc` 桌面已具备；`-sqlite-starter` 复用同一 DAO Jar（含 `mapper/**` 与 `sqlliteMapper/**` 两套），由下面的 `mapper-locations` 选择。
- 若调度模块尚未发布到仓库，需先在其 reactor 执行 `mvn -DskipTests install`，或将桌面加入同一 reactor 联合构建。

## 4.2 MyBatis 装载与方言

桌面现有 DAO 全为注解 Mapper，`application.yml` 未配置 `mapper-locations`。调度模块的 SQLite XML 位于 `classpath:sqlliteMapper/schedule/*.xml`（不在默认 `mapper/**`），**必须显式指定**，否则启动报 `BindingException`：

```yaml
# application.yml
mybatis:
  configuration:
    map-underscore-to-camel-case: true
  mapper-locations: classpath*:sqlliteMapper/schedule/*.xml
```

- 该配置只装载 SQLite 版调度 XML；不会误加载 `mapper/**` 下的 MySQL 版。
- 桌面的注解 Mapper（session/chat/workspace）不受影响。
- 调度模块 `ScheduleRuntimeAutoConfiguration` 自带 `@MapperScan("cloud.changlu.agentforge.service.schedule.dao")`，与桌面 `AgentForgeDesktopServerApplication` 的 `@MapperScan` 互不冲突。

## 4.3 数据库迁移（SQLite 增量脚本）

遵循桌面迁移约定：文件名 `<时间戳>_<描述>.sql`，目录 `agentforge-desktop-server/sql/sqllite/1.0.x/`，单事务、无 `BEGIN/COMMIT`。`DesktopSchemaMigrator` 会扫描 `classpath*:db/sqlite/increment/**/*.sql` 并在启动时执行。

新增 `sql/sqllite/1.0.x/20261213000000_desktop_scheduled_task.sql`（内容取自平台 SQLite 脚本，保持表结构一致）：

```sql
-- 定时任务：Agent 调度链路六张表（SQLite）
CREATE TABLE IF NOT EXISTS ai_agent_task_shade (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    aid           TEXT NOT NULL,
    task_name     TEXT NOT NULL,
    user_id       TEXT NOT NULL,
    point_desc    TEXT,
    schedule_conf TEXT NOT NULL,
    schedule_type INTEGER NOT NULL DEFAULT 0,
    is_commit     INTEGER NOT NULL DEFAULT 0,
    is_deleted    INTEGER NOT NULL DEFAULT 0,
    create_time   TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    modify_time   TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_ai_agent_task_aid  ON ai_agent_task_shade (aid, is_deleted);
CREATE INDEX IF NOT EXISTS idx_ai_agent_task_user ON ai_agent_task_shade (user_id, is_deleted);

CREATE TABLE IF NOT EXISTS schedule_task_shade (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    task_id       INTEGER NOT NULL,
    task_type     INTEGER NOT NULL DEFAULT 1,
    task_conf     TEXT NOT NULL,
    aid           TEXT NOT NULL,
    task_name     TEXT NOT NULL,
    user_id       TEXT NOT NULL,
    schedule_conf TEXT NOT NULL,
    schedule_type INTEGER NOT NULL DEFAULT 0,
    commit_time   TEXT DEFAULT NULL,
    is_deleted    INTEGER NOT NULL DEFAULT 0,
    create_time   TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    modify_time   TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_schedule_task_task_id ON schedule_task_shade (task_id, is_deleted);
CREATE INDEX IF NOT EXISTS idx_schedule_task_aid     ON schedule_task_shade (aid, is_deleted);

CREATE TABLE IF NOT EXISTS schedule_job (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    aid             TEXT NOT NULL,
    task_id         INTEGER NOT NULL,
    user_id         TEXT NOT NULL,
    job_id          TEXT NOT NULL,
    application_id  TEXT DEFAULT NULL,
    job_name        TEXT NOT NULL,
    cyc_time        TEXT NOT NULL,
    exec_start_time TEXT DEFAULT NULL,
    exec_end_time   TEXT DEFAULT NULL,
    status          INTEGER NOT NULL DEFAULT 0,
    is_deleted      INTEGER NOT NULL DEFAULT 0,
    create_time     TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    modify_time     TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_schedule_job_task_time ON schedule_job (task_id, cyc_time, is_deleted);
CREATE INDEX IF NOT EXISTS idx_schedule_job_aid_time  ON schedule_job (aid, cyc_time, is_deleted);
CREATE INDEX IF NOT EXISTS idx_schedule_job_job_id    ON schedule_job (job_id);

CREATE TABLE IF NOT EXISTS schedule_job_expand (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    job_id          TEXT NOT NULL,
    user_id         TEXT NOT NULL,
    log_info        TEXT DEFAULT NULL,
    exec_start_time TEXT DEFAULT NULL,
    exec_end_time   TEXT DEFAULT NULL,
    status          INTEGER NOT NULL DEFAULT 0,
    is_deleted      INTEGER NOT NULL DEFAULT 0,
    create_time     TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    modify_time     TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_schedule_job_expand_job_id ON schedule_job_expand (job_id, is_deleted);

CREATE TABLE IF NOT EXISTS schedule_job_build_trigger (
    id           INTEGER PRIMARY KEY AUTOINCREMENT,
    trigger_time TEXT NOT NULL,
    build_status INTEGER NOT NULL DEFAULT 0,
    error_msg    TEXT DEFAULT NULL,
    is_deleted   INTEGER NOT NULL DEFAULT 0,
    create_time  TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    modify_time  TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_schedule_build_trigger_time ON schedule_job_build_trigger (trigger_time, build_status, is_deleted);

CREATE TABLE IF NOT EXISTS schedule_job_queue (
    id                  INTEGER PRIMARY KEY AUTOINCREMENT,
    job_id              TEXT NOT NULL,
    queue_resource_name TEXT NOT NULL,
    task_id             INTEGER NOT NULL,
    aid                 TEXT NOT NULL,
    stage               INTEGER NOT NULL DEFAULT 0,
    retry_count         INTEGER NOT NULL DEFAULT 0,
    next_retry_time     TEXT DEFAULT NULL,
    is_deleted          INTEGER NOT NULL DEFAULT 0,
    create_time         TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    modify_time         TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_schedule_job_queue_job_id ON schedule_job_queue (job_id);
CREATE INDEX IF NOT EXISTS idx_schedule_job_queue_resource_stage ON schedule_job_queue (queue_resource_name, stage, is_deleted);
CREATE INDEX IF NOT EXISTS idx_schedule_job_queue_next_retry ON schedule_job_queue (stage, is_deleted, next_retry_time);
```

> 说明：SQLite 的 `schedule_job.exec_*_time` 为 `TEXT`，与模块 POJO 的 `Date` 依赖 JDBC 类型推断；平台本地环境已验证可用。联调时需实测「时间列写入/读出」无异常（§7 验收项）。

## 4.4 桌面 Runner：阻塞式执行本地 Agent（核心）

**问题**：`ChatTaskService.submit(...)` 把执行丢到 `chatTaskExecutor` 后立即返回 `messageId`，而调度模块以 `run()` 的**同步返回值**判定实例成败。若 Runner 直接返回，实例会被误判为「运行完成」而实际仍在跑。

**方案**：Runner 阻塞轮询 AI 消息终态，读到结果再返回。终态定义见 `SessionStatusTransfer.isTerminal`：`SUCCEEDED(5)/FAILED(3)/CANCELLED(4)/TIMEOUT_CANCELLED(6)`；`WAITING_HITL(8)` 不是终态。

### 4.4.1 headless 运行（关闭 ask_user + BYPASS）

定时运行无人应答，必须避免 `ask_user` 与审批把会话停在 `WAITING_HITL`。在 `DesktopPermissionModule` 增加 headless 变体，并在 `AgentRuntimeService` 提供 headless 运行入口（改动较小的两处）：

```java
// DesktopPermissionModule：定时任务无人值守构建
public static PermissionInterruptModule buildHeadless(AgentInterruptStore store) {
    return PermissionInterruptModule.builder()
            .activePermissionMode(PermissionMode.BYPASS)
            .interruptStore(store)
            // 不调用 enableAskUser()，无审批规则 => 全部放行
            .build();
}
```

> `AgentRuntimeService.getOrCreate(agent, model, workspacePath, permissionMode)` 目前内部固定走 `DesktopPermissionModule.build(...)`（总会 `enableAskUser`）。需新增一个 `headless` 重载，使用 `buildHeadless` 构造运行时，仅供定时 Runner 调用。

### 4.4.2 阻塞执行服务

```java
// cloud.changlu.agentforge.desktop.modules.schedule.service.ScheduledAgentRunService
@Service
public class ScheduledAgentRunService {

    private static final DateTimeFormatter FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ChatTaskService chatTaskService;
    private final AgentSessionMessageMapper messageMapper;
    private final long pollIntervalMs;   // 默认 1000
    private final long timeoutMs;        // 默认 30 分钟，可配置

    // 任务级串行锁：同一任务复用同一 sessionId 时禁止并发执行
    private final Map<Long, Object> taskLocks = new ConcurrentHashMap<Long, Object>();

    public RunOutcome runBlocking(Long taskId, String aid, String prompt) {
        Object lock = taskLocks.computeIfAbsent(taskId, k -> new Object());
        synchronized (lock) {
            ChatStreamRequest req = new ChatStreamRequest();
            req.setAid(aid);
            req.setMessage(prompt);
            req.setSessionId("sched-" + taskId);   // 每任务一个稳定会话
            req.setMode(2);                         // BYPASS
            ChatTaskSubmitVo submitted = chatTaskService.submit(req);
            return await(submitted.getMessageId(), submitted.getSessionId());
        }
    }

    private RunOutcome await(Long messageId, String sessionId) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            AgentSessionMessagePojo msg = messageMapper.selectById(messageId);
            SessionMessageStatusEnum status =
                    msg == null ? null : SessionMessageStatusEnum.getByCode(msg.getStatus());
            if (SessionStatusTransfer.isTerminal(status)) {
                boolean ok = status == SessionMessageStatusEnum.SUCCEEDED;
                return new RunOutcome(ok, msg.getContent(), sessionId,
                        ok ? null : "status=" + status);
            }
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(pollIntervalMs));
        }
        // 超时兜底：主动停止，避免线程永久占用
        try { chatTaskService.stop(messageId); } catch (RuntimeException ignored) { }
        return new RunOutcome(false, null, sessionId, "定时执行超时");
    }

    public static final class RunOutcome {
        public final boolean success;
        public final String content;
        public final String sessionId;
        public final String error;
        RunOutcome(boolean success, String content, String sessionId, String error) {
            this.success = success; this.content = content;
            this.sessionId = sessionId; this.error = error;
        }
    }
}
```

### 4.4.3 Runner

```java
// cloud.changlu.agentforge.desktop.modules.schedule.runner.DesktopScheduleJobRunner
@Component
public class DesktopScheduleJobRunner implements ScheduleJobRunner {

    private final ScheduledAgentRunService runService;

    @Override
    public boolean supports(Integer taskType) {
        return taskType == null || taskType == ScheduleTaskTypeEnum.AGENT.getCode(); // 1
    }

    @Override
    public ScheduleJobRunResultVo run(JobClient jobClient) {
        AgentTaskConfModel conf = parseConf(jobClient.getTaskConf()); // {aid, pointDesc}
        ScheduledAgentRunService.RunOutcome out =
                runService.runBlocking(jobClient.getTaskId(), conf.getAid(), conf.getPointDesc());

        ScheduleJobRunResultVo vo = new ScheduleJobRunResultVo();
        vo.setSessionId(out.sessionId);
        vo.setRes(out.success ? out.content : out.error);
        vo.setState(out.success ? ScheduleRunState.SUCCESS : ScheduleRunState.MODEL_CALL_ERROR);
        return vo;
    }
}
```

> 结果 `sessionId + res` 会被模块序列化进 `schedule_job_expand.log_info`，前端「查看运行结果」按 `{sessionId,res}` 解析即可（与 agentx 一致）。`res` 建议为 Markdown，前端用 `markdown-it` 渲染。

## 4.5 会话归属策略

- **默认**：`sessionId = "sched-" + taskId`，每任务一个稳定会话，历史集中；配合 §4.4.2 的任务级锁保证同任务串行，不同任务并行。
- **可选**：改为 `sessionId = "sched-" + taskId + "-" + jobId`，每次运行独立会话，回放隔离但会刷屏。
- 定时会话会出现在任务看板与左栏会话列表；建议在 `AgentSessionService.initChat` 对 `sched-` 前缀的标题加「【定时】」标识，便于区分（可选增强）。

## 4.6 启动补偿（适配桌面生命周期）

模块默认行为：`dispatchDueJobs` 扫描 `cyc_time ∈ [now-3天, now]`，`ScheduleJobRecoverTask` 启动时恢复队列与断点。桌面端补充「无实例才生成」的启动补偿：

```java
// cloud.changlu.agentforge.desktop.modules.schedule.DesktopScheduleStartupRunner
@Component
public class DesktopScheduleStartupRunner implements ApplicationRunner {

    private final IJobBuildService jobBuildService;
    private final ScheduleJobMapper scheduleJobMapper;

    @Override
    public void run(ApplicationArguments args) {
        LocalDate today = LocalDate.now(ZONE);
        prepareIfAbsent(today);          // 补齐今日（应用可能在 22:00 前未运行）
        prepareIfAbsent(today.plusDays(1)); // 预生成次日，避免 22:00 关闭导致缺口
    }

    private void prepareIfAbsent(LocalDate date) {
        String start = date.atStartOfDay().format(CYC_TIME);
        String end = date.plusDays(1).atStartOfDay().format(CYC_TIME);
        List<ScheduleJobPojo> existing = scheduleJobMapper.selectDueJobs(start, end, null, 1);
        if (existing != null && !existing.isEmpty()) {
            return; // 该日已有实例：绝不删除重建，避免重复执行当日已完成的实例
        }
        jobBuildService.buildTargetDayInstances(date);
    }
}
```

> 为什么加「该日无任何实例才生成」的前置判断：`buildTargetDayInstances` 会先删除该日全部实例再按 cron 重建；若每次启动都无条件调用，同日多次重启会把已执行的实例重新置为 `WAIT_SUBMIT` 而**重复执行**。加判断后：正常常驻运行时不触发；只有「应用整天关闭导致该日零实例」时才补齐一次。

**关闭期间语义（明确写入产品说明）**：

- 应用未运行时**不执行**任何定时任务；
- 重启后：近 3 天内到期的 `WAIT_SUBMIT` 实例会被 `ScheduleJobRecoverTask`/`dispatchDueJobs` **补发执行**（可能一次补多条）；
- 超过 3 天的历史到期实例不补发；
- 若希望「重启不补发、只跳过」，可在桌面侧覆盖 `ScheduleRuntimeProperties`（关闭 dispatch 后手工按策略处理），或后续给模块增加「跳过历史」开关——v1 采用模块默认补发，注明风险。

## 4.7 运行参数与配置

`application.yml` 增加：

```yaml
agent:
  schedule:
    dispatch-fixed-delay-ms: 2000   # 模块 @Value 读取，桌面适度放慢
```

如需覆盖线程池/队列/批量（默认见 `DefaultScheduleRuntime`：queue 1000、runPool 50/50/1、submitQueue 100、batch 100、cleanupLead 5），声明同类型 Bean 即可自动让位：

```java
@Configuration
public class DesktopScheduleRuntimeConfig {
    @Bean
    public ScheduleRuntimeProperties scheduleRuntimeProperties() {
        // 桌面任务量小：缩小线程池与批量，避免启动补发风暴
        return new DesktopScheduleRuntimeProperties(); // 实现接口，覆盖 runPool/batch 等
    }
}
```

## 4.8 对外 REST 接口（模块自动装配，前缀 `/api/schedule`）

| 方法 | 路径 | 用途 | 前端动作 |
| --- | --- | --- | --- |
| POST | `/api/schedule/agent-task/upsert` | 新建/修改草稿，返回 `id` | 新建/编辑保存 |
| POST | `/api/schedule/agent-task/page` | 分页查草稿 | 列表 + 角标计数 |
| POST | `/api/schedule/agent-task/delete/{id}` | 删除草稿 | 删除 |
| POST | `/api/schedule/task/submit/{taskId}` | 提交并生成近期实例 | 保存生效 |
| POST | `/api/schedule/task/page` | 查已提交任务 | 「运行记录」定位 submittedTaskId |
| POST | `/api/schedule/task/schedule-type/{taskId}?scheduleType=` | 冻结/恢复 | 冻结/恢复 |
| POST | `/api/schedule/task/offline/{id}` | 下线 | （预留，v1 不用） |
| POST | `/api/schedule/job/page` | 分页查实例 | 运行记录 |
| POST | `/api/schedule/job/rerun` | 重跑（body `{id}`） | 重跑 |
| GET | `/api/schedule/job/log/{jobId}` | 取运行结果 | 查看运行结果 |
| POST | `/api/schedule/job/build-immediate/{taskId}` | 立即生成实例 | （预留「立即运行一次」） |

> 鉴权：`DesktopTokenFilter` 为全局 `@Order(HIGHEST_PRECEDENCE)` 的 `OncePerRequestFilter`，对 `/api/schedule/*` 同样生效（空 token 时全放行，符合开发模式）。

## 4.9 异常处理

- 宿主需把 `ScheduleValidationException` 映射为统一响应；桌面 `GlobalExceptionHandler` 可加一条分支，返回 `ApiResponse.fail(400, msg)`。
- Runner 内部异常由模块统一记为 `RUN_FAILED` 并写 `log_info`；不要在 Runner 内吞掉后再返回成功。

---

# 五、前端 UI 集成（对齐 agentx）

## 5.1 入口与布局

在 `ChatWorkbench.vue` 的 `.chat-toolbar` 内、任务看板入口旁新增「定时任务」入口 + 数量徽标（与 agentx 的 `section-count` 一致）：

```vue
<!-- ChatWorkbench.vue 工具栏 -->
<button class="toolbar-entry" @click="scheduleDialogVisible = true">
  <i class="el-icon-alarm-clock" />
  <span>定时任务</span>
  <span class="entry-count">{{ scheduleTaskCount }}</span>
</button>

<ScheduledTaskDialog
  :visible.sync="scheduleDialogVisible"
  :aid="currentAid"
  @count-change="scheduleTaskCount = $event" />
```

数量来源：`pageAgentScheduleTasks({currentPage:1,pageSize:1,aid})` 取 `data.totalCount`。

## 5.2 任务列表弹窗

移植 `SandboxScheduleTaskDialog.vue`：

- `el-dialog` 980px（`min(980px, calc(100vw-48px))`），`top=7vh`，`append-to-body`，`@open="loadTasks"`。
- 顶部工具条：左侧标题「当前 Agent 的定时任务 + 说明」，右侧「新建任务」。
- 列表卡片：图标 + 名称 + `已冻结` 徽标 + 描述 + `周期文案 · 下次执行/已冻结` + 右侧操作（编辑/删除/冻结恢复/运行记录）。
- 空态：虚线框 + `el-icon-date` + 「暂无定时任务」。
- 分页：`el-pagination`。

## 5.3 新建/编辑（含 QuartzCronBuilder）

字段与校验同 agentx：

| 字段 | 组件 | 约束 |
| --- | --- | --- |
| 任务名称 `taskName` | `el-input` | ≤100，`show-word-limit`，必填 |
| 目标描述 `pointDesc` | `el-input textarea` | 7 行，≤10000，必填 |
| 生效配置 `scheduleConf` | `QuartzCronBuilder` | 必填；生成 6 位 Quartz cron |

`QuartzCronBuilder.vue` **原样移植**（Vue2 + Element UI 兼容）：

- props：`value/disabled/showPreview/showGenerateType/defaultPeriod/defaultGenerateType/userFriendly`；
- 定时任务使用 `userFriendly=true`、`:show-preview="false"`、`:show-generate-type="true"`；
- 周期：分钟/小时/天/周/月（隐藏自定义）；生效方式：当天(`scheduleType=1`) / 明天(`scheduleType=0`)；
- `@change` 回传 `{cron, period, generateType}` → 父组件映射 `conf / displayType / scheduleType`。

## 5.4 冻结 / 恢复 / 删除

- 冻结/恢复：`updateSubmittedScheduleType(taskId, frozen?0:1)`，二次确认 + 刷新。`isFrozen = Number(task.scheduleType)===1`。
- 删除：`deleteAgentScheduleTask(id)`，提示「今天尚未执行的安排会同步取消，历史执行记录会保留」。
- 卡片「下次执行」文案：冻结 → 「已冻结，恢复后继续执行」；否则 → `nextExecutionTime` 或「暂无后续执行时间」。

## 5.5 运行记录 / 查看结果 / 重跑

- **运行记录**：先 `pageScheduleTasks({pageSize:1000, aid})` 找到 `item.taskId===task.id` 的 `submittedTaskId`，再 `pageScheduleJobs({taskId:submittedTaskId, aid, startCycTime?, endCycTime?})`。时间范围用 `el-date-picker type=datetimerange value-format="yyyyMMddHHmmss"`。
- 表格列：实例名称 / 运行时间(`cycTime`) / 状态(`el-tag`+`statusDesc`) / 开始 / 结束 / 操作。
- **查看结果**：`getJobLogInfo(jobId)`，尝试 `JSON.parse` 得到 `{sessionId,res}`，`res` 用 `markdown-it` 渲染；解析失败按 `<pre>` 原文展示。可选「打开会话」按钮跳转到对应 `sessionId`。
- **重跑**：`rerunScheduleJob({id})`，二次确认后刷新。

## 5.6 状态徽标映射（按本模块 `JobStatusEnum`）

| `status` | 含义 | `el-tag` type |
| --- | --- | --- |
| 5 RUN_SUCCESS | 运行完成 | `success` |
| 6 SUBMIT_FAILED | 提交失败 | `danger` |
| 7 RUN_FAILED | 运行失败 | `danger` |
| 9 RUN_FAILED_SERVER_DOWN | 运行失败-服务重启 | `danger` |
| 8 FROZEN | 已冻结 | `warning` |
| 0 WAIT_SUBMIT / 2 SUBMITTING / 3 SUBMIT_SUCCESS / 4 RUNNING | 进行中类 | `info` |
| 其他 | 未知 | `info` |

可重跑：`status ∈ {5,7,8,9}`（对应 `JobStatusEnum.canRerun()`）。

## 5.7 API 模块与响应码适配

新增 `src/api/schedule.js`（与 agentx `scheduleApi.js` 同构）：

```js
import { post, request } from './client'

export const pageAgentScheduleTasks = (data) => post('/api/schedule/agent-task/page', data)
export const upsertAgentScheduleTask = (data) => post('/api/schedule/agent-task/upsert', data)
export const deleteAgentScheduleTask = (id) => post(`/api/schedule/agent-task/delete/${id}`)
export const pageScheduleTasks = (data) => post('/api/schedule/task/page', data)
export const submitScheduleTask = (taskId) => post(`/api/schedule/task/submit/${taskId}`)
export const updateSubmittedScheduleType = (taskId, scheduleType) =>
  request(`/api/schedule/task/schedule-type/${taskId}?scheduleType=${scheduleType}`, { method: 'POST' })
export const pageScheduleJobs = (data) => post('/api/schedule/job/page', data)
export const rerunScheduleJob = (id) => post('/api/schedule/job/rerun', { id })
export const getJobLogInfo = (jobId) => request(`/api/schedule/job/log/${jobId}`)
```

**响应码兼容**：调度模块成功响应 `code=200`，而 `client.js` 仅认 `0`。最小改动：

```js
// src/api/client.js request()
if (body && typeof body === 'object' && 'code' in body) {
  if (body.code !== 0 && body.code !== 200) throw new Error(body.msg || '请求失败')
  return body.data
}
```

> 该改动向后兼容（既有接口仍为 `0`）。

## 5.8 主题与样式

- 桌面工作台存在深/浅色主题，移植 agentx 的弹窗样式时，同样使用 `append-to-body` 下的**非 scoped** 全局类，并按根节点属性（如 `html[data-workbench-theme]`）切换配色。
- 复用 agentx 的卡片、空态、徽标、遮罩模糊样式；主色沿用桌面现有主题（不引入 agentx 的 `#10a37f` 除非主题一致）。

---

# 六、关键流程时序（文字版）

**新建并生效**

```text
用户填表 → 保存
  → POST /agent-task/upsert {id,null; aid; taskName; pointDesc; scheduleType=0; scheduleConf=JSON{days}}
  → 返回 draftId
  → POST /task/schedule-type/{draftId}?scheduleType=0
  → POST /task/submit/{draftId}
       · 写 schedule_task_shade
       · buildImmediateInstances（scheduleConf.scheduleType=1 时生成当天剩余实例）
  → 刷新列表 + 角标
```

**到点执行**

```text
ScheduleJobDispatchTask(@Scheduled fixedDelay)
  → dispatchDueJobs 扫描 WAIT_SUBMIT 到期实例
  → JobManager → JobQueueDealer → JobSubmitDealer
  → ClientProxy 派发 → DesktopScheduleJobRunner.run
  → ScheduledAgentRunService.runBlocking（submit + 轮询终态 + 取 content）
  → 返回 ResultVo{res, sessionId, state}
  → schedule_job 终态 + schedule_job_expand.log_info
```

**重启恢复**

```text
Spring 启动 → DesktopSchemaMigrator 执行增量 SQL（首次建 6 表）
  → DesktopScheduleStartupRunner 生成今日/次日实例
  → ScheduleJobRecoverTask 恢复队列/断点补发
  → 后续由 dispatchDueJobs 正常驱动
```

---

# 七、分阶段落地与验收

## 7.1 阶段划分

| 阶段 | 内容 | 产出 |
| --- | --- | --- |
| P0（必做） | 依赖/迁移/Mapper/配置；`DesktopScheduleJobRunner` + `ScheduledAgentRunService`（阻塞、headless）；启动补偿；前端列表/新建/编辑/冻结/删除/运行记录/结果/重跑 | 端到端可用 |
| P1（增强） | 「立即运行一次」接 `build-immediate`；结果「打开会话」；定时会话标题「【定时】」前缀；运行完成复用 Dock 提醒 | 体验完善 |
| P2（演进） | 升级 JRE 后接入 `-agent-tool`（模型自建定时任务）；任务队列可视化；跨 Agent 聚合 | 能力扩展 |

## 7.2 验收要点

| 项 | 预期 |
| --- | --- |
| 首启建表 | 6 张 `schedule_*`/`ai_agent_task_shade` 表存在，`desktop_schema_migration` 有记录 |
| Mapper 装载 | 启动无 `BindingException`；`/api/schedule/agent-task/page` 返回 `code 200` |
| 新建生效 | upsert + submit 后 `schedule_job` 出现 `WAIT_SUBMIT` 实例 |
| 到点执行 | 到点后 `DesktopScheduleJobRunner` 被调用，`ai_agent_session` 新增一条定时会话 |
| 结果落库 | `schedule_job.expand` 的 `log_info` 为 `{sessionId,res}`，前端可渲染 Markdown |
| 冻结 | 冻结后实例不再派发（`isPutQueue` 置 FROZEN），恢复后继续 |
| 重跑 | 已结束/失败/冻结实例可通过 `rerun` 重新入队 |
| 重启恢复 | 重启后未完成实例按策略恢复/补发，不产生重复执行 |
| 关闭语义 | 应用关闭期间无执行；重启补齐符合 §4.6 说明 |
| 鉴权 | 带 token 正常；错误 token 返回 401 |
| 兼容性 | Java 8 运行；未引入 Java17 的 `-agent-tool` |

---

## 7.3 P0 落地记录（2026-12-13）

已完成的代码改动与验证：

| 层 | 改动 | 验证 |
| --- | --- | --- |
| 依赖 | `pom.xml` 新增 `agentforge-service-schedule-sqlite-spring-boot-starter:1.0.4`（已 `mvn install` 到本地仓库） | `mvn package` 通过 |
| 配置 | `application.yml` 增加 `mybatis.mapper-locations` 与 `agent.schedule.dispatch-fixed-delay-ms` | 启动无 `BindingException` |
| 迁移 | 新增 `sql/sqllite/1.0.x/20261213000000_desktop_scheduled_task.sql`（6 张表） | 启动后 `.tables` 含全部 `schedule_*`；台账记录写入 |
| 执行器 | `DesktopScheduleJobRunner` + `ScheduledAgentRunService`（阻塞轮询终态） | `mvn compile` 通过 |
| headless | `DesktopPermissionModule.buildHeadless` + `AgentRuntimeService` 重载 + `ChatStreamRequest.headless` | 编译通过 |
| 启动补偿 | `DesktopScheduleStartupRunner`（当日/次日「无实例才生成」） | 冒烟生成 2 条 `build_status=2` 构建记录 |
| 接口 | 调度 Controller 自动装配 | `POST /api/schedule/agent-task/page` 返回 `{"code":200,...}` |
| 前端 | `client.js` 兼容 200、`api/schedule.js`、`QuartzCronBuilder.vue`、`ScheduledTaskDialog.vue`、`ChatWorkbench` 入口 | `npm run build` 通过 |

> 冒烟环境：JDK21 直接运行打包 jar（正式打包仍为 JRE8），端口 43999，`AGENTFORGE_DESKTOP_ROOT_DIR=/tmp/afd-test`；日志显示 `ScheduleJobDispatchTask` 每 2s 正常轮询、无待分发实例告警。

---

## 7.4 Agent Tool：模型自主管理定时任务（2026-12-14）

复用 `agentforge-service-schedule-agent-tool`，使其成为当前 Agent 可直接调用的工具集（`list/create/update/state/delete/runs/rerun/result`）。

### 模块改造（JDK8 + AgentForge 原生工具）

原模块为 Java 17 + LangChain4j，与桌面「JRE8 + `LocalToolFactory`/`@Tool`」不兼容，已直接改造：

| 文件 | 改造 |
| --- | --- |
| `pom.xml` | `source/target=8`，移除 `langchain4j-core`，新增 `agentforge-model-api` |
| `ScheduleManagementTool` | 注解改为 `cloud.changlu.agentforge.model.tool.Tool/@P`；周期参数**扁平化**（`DefaultToolExecutor` 不反序列化嵌套 POJO），内部组装 `ScheduleSpec` |
| `ScheduleSpec` | 去除 LangChain4j 注解，保留内部 DTO |
| `ScheduleExpressionCompiler` / `ScheduleToolFacade` / `ScheduleAgentCapabilityFactory` / 审批 Formatter | Java 17 语法降级为 JDK8（switch、`List.of`、`toList`、文本块、`var`、`instanceof` 模式） |
| `ScheduleApprovalDescriptionResolver` / `ToolApprovalContentEnricher`（新增） | Resolver 集中持有全部 Formatter；Enricher 将「中断内容 Map」通用增强为 `approval{markdown,html}`，宿主仅需注入 |
| `ScheduleAgentCapabilityFactory` 提示词 | 仅保留定时任务能力说明，移除沙箱/Bash/crontab/控制台等环境描述 |

**包结构（统一到 `cloud.changlu.agentforge.service.schedule.tool`）**：

```text
tool/
├── ScheduleAgentCapabilityFactory / ScheduleExpressionCompiler
├── ScheduleManagementTool / ScheduleToolFacade / ScheduleToolTransactionService
├── approval/            # Resolver、Formatter 配置、ToolApprovalContentEnricher、formatter/*
├── domain/              # 实体/模型按子域分包
│   ├── schedule/ScheduleSpec
│   ├── context/ScheduleAgentToolContext
│   ├── approval/ToolApprovalDescription·ToolApprovalDescriptionContext
│   ├── capability/CapabilityToolAssembly
│   └── permission/PermissionRule·PermissionBehavior
├── exception/ScheduleToolException
└── spi/ScheduleToolPrincipal·ToolApprovalDescriptionFormatter
```

### 桌面装配

| 位置 | 动作 |
| --- | --- |
| `DesktopScheduleToolConfiguration` | `@ComponentScan("...service.schedule.tool")` 装配模块 Bean；提供单用户 `ScheduleToolPrincipal`（no-op） |
| `AgentRuntimeService` | `bindScheduleCapability` 统一收集 tools/systemPrompt/permissionRules 并注入 `LocalToolFactory`；默认全部安装（`scheduleEnabled` 默认 true） |
| `DesktopPermissionModule` | 5 个写工具（create/update/state/delete/rerun）注册 `ASK`，只读工具直接执行（与 agentx 一致） |
| `DesktopInterruptEventContentFactory` | 对 `PERMISSION_APPROVAL` 的定时写工具注入 `approval{markdown,html}` |
| `PermissionApprovalStep.vue` | 渲染 `item.approval.markdown`（复用 `MarkdownView`） |
| `DesktopScheduleJobRunner` | 对 `ScheduledAgentRunService` 使用 `@Lazy`，断开 `Runner→RunService→ChatTask→Runtime→…→JobManager→Runner` 循环依赖 |

### 框架层结论（为什么不是 middleware）

- `agent-core`/`harness` **没有** `ToolApprovalDescriptionFormatter` 之类的 SPI；权限只有 `PermissionInterruptModule` + `PermissionRule`/`PermissionDecision` + 中断快照。
- `InterruptRequest`/`AgentSuspendInfo` 为**不可变对象**，middleware 的 `onInterruptRequested` 无法回写描述。
- 因此审批描述由**宿主的中断事件内容工厂**注入（桌面即 `DesktopInterruptEventContentFactory`），模块只提供 `ScheduleApprovalDescriptionResolver` 与 `ToolApprovalContentEnricher`（对中断内容 Map 做通用增强）。

> 验证：`agent-tool` 以 JDK8 目标编译，单测 **21** 个通过；`agentforge-service-schedule` reactor `package` 通过；桌面 `mvn test` 累计 **64** 个通过、`package` 通过；启动冒烟无循环依赖/Bean 冲突，`/api/local/health` 与 `/api/schedule/agent-task/page` 正常；前端 `npm run build` 通过。

---

## 7.5 任务执行配置 task_conf 与任务级模型/工作空间（2026-12-14）

### 表结构统一：草稿表改用 task_conf

- `ai_agent_task_shade` 移除 `point_desc`，新增 `task_conf`（JSON：`{aid, pointDesc, modelId?, workspaceId?}`），与 `schedule_task_shade.task_conf` 同构。
- 增量 SQL：
  - AgentForge：`agentforge-service/sql/{increment,sqllite}/1.0.x/20261215000000_v1.0.x.sql`（MySQL/SQLite，旧数据回填 `task_conf` 后 DROP `point_desc`）。
  - 桌面：`agentforge-desktop-server/sql/sqllite/1.0.x/20261215000000_desktop_schedule_task_conf.sql`。
- 前端保存：`ScheduledTaskDialog.saveTask` 传 `taskConf: JSON.stringify({aid, pointDesc, modelId?, workspaceId?})`；后端列表/编辑回显仍派生平铺 `pointDesc` 及 `modelId/workspaceId`，前端无需自行解析。

### 任务级可选模型与工作空间

| 层 | 实现 |
| --- | --- |
| 数据 | `AgentTaskConfModel` 增加可选 `modelId`、`workspaceId`；`ScheduleTaskVo` 增加对应字段（草稿与已提交均由 `taskConf` 派生） |
| 前端 | 弹窗新增「执行模型（可选）」下拉与「工作空间（可选）」`WorkspacePicker`（搜索/新建/打开本地文件夹/输入路径添加/取消选择），两者均可留空；`ChatWorkbench` 传入 `availableModels`、`workspaces`，新建工作空间通过 `workspace-created` 回写列表并自动选中 |
| 执行 | `DesktopScheduleJobRunner` 解析 `taskConf` → `ScheduledAgentRunService.runBlocking(taskId, aid, prompt, modelId, workspaceId)` → 写入 `ChatStreamRequest.modelId/workspaceId`；模型由 `effectiveModelId` 生效，工作空间由 `WorkspaceBindingService.prepare` 绑定 |
| 会话复用 | `WorkspaceBindingService.prepare` 改为「显式 `workspaceId` 优先」：即使定时任务复用 `sched-<taskId>` 会话，也会校验并更新会话工作空间绑定，保证任务级工作空间切换生效 |

验证：E2E 创建 workspace + 带 `modelId/workspaceId` 的 `taskConf` → 草稿/已提交分页均正确回显 → 提交生成实例 → 清空选择后回显 `null`；单测新增 `explicitWorkspaceOverridesExistingSessionBinding`。

### 执行链路稳定性：系统代理自动适配

详见同级目录 `默认后端启动后系统代理优化/默认后端启动后系统代理优化方案.md`：`DesktopSystemProxySupport` 在 `main()` 启动前自动配置 `http(s).proxyHost/Port`（显式 JVM 参数 → 环境变量 → macOS `scutil --proxy` → `useSystemProxies` 兜底），并设置 `http.nonProxyHosts` 排除本地地址，避免 `HttpURLConnection` 直连导致模型中转域名 TLS 握手失败。

---

# 八、风险与边界

| 风险 | 说明 | 缓解 |
| --- | --- | --- |
| 响应码不一致 | 200 vs 0 | `client.js` 兼容 `{0,200}` |
| Mapper XML 未加载 | SQLite XML 不在默认目录 | 显式 `mapper-locations` |
| Runner 早退误判 | submit 异步 | 阻塞轮询终态 |
| HITL 挂起 | 无人应答 | headless（BYPASS+关 ask_user）+ 超时停止 |
| 时间列类型 | SQLite TEXT ↔ POJO Date | 联调实测；必要时注册 TypeHandler |
| 启动补发风暴 | 3 天内多条到期一次执行 | 「无实例才生成」补偿 + 缩小批量/线程池；明确产品语义 |
| 22:00 缺次日实例 | 应用可能已关闭 | 启动补偿生成今日/次日（仅该日无实例时） |
| 版本对齐 | 调度模块版本随 reactor | 已验证解析为 `1.0.4` 并 install 到本地仓库 |
| 同会话并发 | 复用 sessionId | 任务级锁串行 |

---

# 九、关键文件索引

**后端（新增）**
- `agentforge-desktop-server/src/main/java/cloud/changlu/agentforge/desktop/modules/schedule/runner/DesktopScheduleJobRunner.java`
- `.../modules/schedule/service/ScheduledAgentRunService.java`
- `.../modules/schedule/DesktopScheduleStartupRunner.java`
- `.../modules/schedule/config/DesktopScheduleRuntimeConfiguration.java`、`DesktopScheduleRuntimeProperties.java`、`DesktopScheduleToolConfiguration.java`
- `.../config/DesktopSystemProxySupport.java`、`.../config/mybatis/SqliteDateTypeHandler.java`、`DesktopMyBatisConfiguration.java`
- `.../modules/chat/governance/DesktopPermissionMode.java`
- `agentforge-desktop-server/sql/sqllite/1.0.x/20261213000000_desktop_scheduled_task.sql`
- `agentforge-desktop-server/sql/sqllite/1.0.x/20261214000000_desktop_session_channel.sql`
- `agentforge-desktop-server/sql/sqllite/1.0.x/20261215000000_desktop_schedule_task_conf.sql`

**后端（改动）**
- `agentforge-desktop-server/pom.xml`（新增 SQLite starter 依赖）
- `agentforge-desktop-server/src/main/resources/application.yml`（`mybatis.mapper-locations`、`agent.schedule.dispatch-fixed-delay-ms`）
- `.../config/DesktopPermissionModule.java`、`.../modules/agent/runtime/AgentRuntimeService.java`（headless 运行）
- `.../common/GlobalExceptionHandler.java`（映射 `ScheduleValidationException`，可选）

**前端（新增）**
- `agentforge-desktop-ui/src/api/schedule.js`
- `agentforge-desktop-ui/src/components/ScheduledTaskDialog.vue`
- `agentforge-desktop-ui/src/components/QuartzCronBuilder.vue`（移植自 agentx）

**前端（改动）**
- `agentforge-desktop-ui/src/pages/workbench/ChatWorkbench.vue`（入口 + 角标 + 挂载）
- `agentforge-desktop-ui/src/api/client.js`（成功码兼容 `{0,200}`）

**参考源码**
- 调度内核：`AgentForge/agentforge-service/agentforge-service-backend/agentforge-service-schedule/`（README + `-service`/`-web`/`-spring-boot-starter`）
- UI 参考：`agentx-platform-desktop-ui/src/views/sandbox/components/SandboxScheduleTaskDialog.vue`、`src/components/QuartzCronBuilder.vue`、`src/api/scheduleApi.js`

---

# 附：与既有文档的关系

- 《任务看板（右上角任务视角）设计》：本方案的定时会话会进入任务看板，二者互补——看板看「当前所有会话状态」，定时任务管「未来按节奏自动发起会话」。
- 《定时任务会话渠道类别（channel_type）设计实现》：见同目录 `定时任务会话渠道类别设计实现.md`；说明 `ai_agent_session.channel_type` 枚举（0=正常对话、1=定时任务）、增量 SQL、`initChat` 写入与左侧列表 `channel_type=0` 过滤。
- 《定时任务工具名与前端展示映射》：见同目录 `定时任务工具名与前端展示映射.md`；8 个 Schedule Tool 的中文展示名/图标/只读与 ASK 权限对照表。
- 《默认后端启动后系统代理优化》：见同级目录 `默认后端启动后系统代理优化/默认后端启动后系统代理优化方案.md`；后端启动期系统代理自动适配，解决模型链路 TLS 握手失败。
- 《AgentForge-Desktop 对话交互、HITL 与停止实现详解》：Runner 复用其 `ChatTaskService.submit` 与消息终态机制；headless 需规避其 HITL 挂起路径。
- 《AgentForge-Desktop 任务计划 Todo 列表展示设计实现方案》：Todo 是单次运行内的计划，与定时调度无冲突。
- 《任务完成提醒（Dock 跳动与任务栏闪烁）》：可作为定时任务执行完成的提醒复用点（P1）。
