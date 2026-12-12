参考文档：https://www.yuque.com/changlu-azwmm/ondbyf/anrumkyi5k0ng2g9

后端文档访问地址：127.0.0.1:1793/doc.html

# 脚手架指南

## 前端脚手架

项目模块：agentforge-desktop-backend-ui

技术栈：vue2+vite+element ui

说明：

1. 目前标准的http请求已封装在request.js中，扩展api接口统一在api目录下。
2. 页面统一封装在views目录下；组件统一封装在components目录下；工具类写在特定的utils目录下；assets目录下放置资源文件。
3. 复杂页面场景需要拆分vue组件来解耦，对于可复用的组件统一在components目录下。

启动服务命令：

```npm
npm run dev
```

打包服务命令：

```npm
# 开发环境打包
npm run build:dev

# 生产环境打包
npm run build:prod
```

## 后端脚手架

项目模块：agentforge-desktop-backend-server

技术栈：JDK17+springboot+springmvc+mybatis

说明：

1. 后端脚手架中已经配置好了mybatis配置，实现功能采用前后端分离实现，三层设计特定的一个功能模块可参考在modules/xxx 中的三层 controller、service、dao来实现
   相应的dao的xml需要写在resources目录下。
2. 配置文件会默认去读取工程目录下的conf/application.yaml。。
3. 支持拆包、打包服务。

## 运维部署

启动服务脚本命令统一维护在deploy/bin，一般不会直接使用到。

快捷编译、打包和服务器部署脚本位于 `bin/quick`，使用说明见 `bin/quick/README.md`。

```bash
cd bin/quick

# 一键部署前端
./deploy.sh -f

# 一键部署后端
./deploy.sh -b

# 一键部署全部
./deploy.sh
```

## 用户账号、内置模型与积分

本模块沿用脚手架的 **JDK 17 / Spring Boot 3.2 / MyBatis / MySQL 8**；桌面端继续使用自己的 Java 8 / Spring Boot 2.7 运行时。

### 业务目录

后端 `src/main/java/com/agentforge/backend/modules/` 按业务划分：

- `auth`：管理员 / 用户 JWT 登录和权限校验，复用用户、API Key 业务数据。
- `user`：账号创建、禁用、删除、密码重置；创建账号同时初始化积分账户和 API Key。
- `credit`：账户余额、不限积分、追加积分、积分流水与筛选分页。
- `group`：模型分组与轮询 / 优先级策略。
- `channel`：渠道、加密上游凭证、连通性测试和渠道模型映射。
- `model`：内置模型、计费参数、能力与脱敏投影。
- `apikey`：用户 Key 哈希、脱敏查询、生成 / 重置。
- `gateway`：OpenAI 接口、OpenAI / Anthropic 转发、流式转换、usage 归一化、预扣和结算；通过积分 / 用量模块的 DAO 持久化。
- `dashboard`：用量明细、统计聚合、趋势、Top 榜、用户下钻与 CSV 导出。

各业务分别维护 controller / service / dao 和 resources 下对应的 Mapper XML。`common/platform` 仅放密码学、异常、白名单 CRUD 等通用基础设施，不承载业务流程。Controller 不直接访问 DAO。

前端 `src/api/<业务>/index.js` 分别封装请求，`src/views/<业务>/` 分别维护页面；账号积分弹窗位于 `views/users/components/`，通用表格、筛选和图表放在 `components/`。

### 初始化与启动

1. 配置 `conf/application.yaml` 中的 MySQL 连接。
2. 使用现有升级脚本执行增量 SQL：`sql/increment/1.0/20261210140000_user_model_credit.sql`，不要直接在业务数据库中重复执行。升级脚本先 `--dry-run` 检查。
3. 在启动后端的环境中配置以下变量（主密钥必须跨重启保持一致）：

```bash
# 用 openssl rand -base64 32 生成并保存独立的 AES 主密钥。
export PLATFORM_MASTER_KEY='<32 字节随机值的 Base64>'
# 用另一个独立随机值作为 JWT 签名密钥，至少 32 个字符。
export PLATFORM_JWT_SECRET='<独立的随机签名密钥>'
export PLATFORM_ADMIN_USERNAME='<初始管理员账号>'
export PLATFORM_ADMIN_PASSWORD='<至少 8 字符、不超过 72 字节的密码>'
```

缺少合法主密钥或 JWT 密钥时后端拒绝启动。首次启动在账号不存在时创建管理员；重复启动不会覆盖密码。创建完成后可以移除管理员初始化环境变量。密码重置会使既有 JWT 失效。

后端按原脚手架脚本启动，默认端口 `1793`；本地前端在 `agentforge-desktop-backend-ui` 执行 `npm run dev`，`/admin/api` 经 Vite 代理访问后端。生产 `npm run build:prod` 的 `dist/` 放到 `conf/static/`，API 默认同源；可用 `VITE_API_URL` 覆盖。

### 管理员配置顺序

建立分组 → 新建内置模型 → 建立同组渠道 → 配置渠道模型映射 → 建立用户并追加积分。没有启用映射或没有可用渠道的模型不会下发。渠道密钥编辑留空保留旧值，查询接口不返回密文或明文。模型已建立映射后，修改编码 / 分组须先处理对应映射。

账号创建 / Key 重置只返回一次明文用户 Key；数据库只保存 SHA-256 哈希。桌面端可以填写管理员提供的 Key，也可以明确选择重置。重置后此账号其他设备的旧 Key 立即失效。

### 桌面端接入

`agentforge-desktop-ui/scripts/conf/package.json` 的 `manageSystemConf` 为构建期配置：

- `isOpen=true` 显示平台账号入口，登录后合并内置模型；`baseUrl` 填统一后台根地址，不带 `/open/v1` 或 `/v1`。留空时可在登录窗口填写。
- `isOpen=false` 不创建账号组件、不请求账号接口，模型列表使用 `includePlatform=false`，仅展示本地模型。

账号密码仅用于登录，JWT 和用户 Key 保存在桌面运行时的 `<rootDir>/account/session.enc`；本地 AES 密钥文件和目录限制为当前用户访问。渲染进程不接收 JWT 或明文用户 Key。退出会删除持久化会话并清理模型及 Agent 缓存。

PLATFORM 使用稳定的负数 ID（48 位 SHA-256 派生值，位于 JavaScript 安全整数范围），不写入 `models.json`；LOCAL 原有配置兼容。账号设置、模型设置和工作台模型下拉均已接通。

### 计费与统计口径

- 1 积分默认对应 5200 个计费 token，使用 `platform.tokens-per-credit` 配置；积分保留 4 位小数。
- 请求先锁定账户预扣，完成后按 usage 多退少补；上游失败、流式未正常结束或结算事务失败退回预扣。
- `af_usage_log.request_id` 唯一约束与账户锁共同保证幂等；免费 / 不限积分请求仍写入用量及 0 积分消耗流水。
- 渠道和账户状态在认证、路由时校验；JWT 与用户 API Key 的鉴权分离。
- 看板只统计成功完成的调用。当前无失败请求表，所以页面明确不展示无法计算的成功率 / 失败率。`is_free` 保存调用时定价快照，避免免费调用占比受后续模型修改影响。
- 数据库连接统一使用 `+08:00` 会话时区；筛选结束时间为开区间，CSV 使用 UTF-8 BOM 并处理公式注入。
- v1 不自动恢复进程崩溃时悬挂的预扣，需要人工对账；自动故障转移、重试、多 Key 池、限流、周期套餐属于后续阶段。

### 验证

```bash
cd agentforge-desktop-backend-server
mvn test
cd ../agentforge-desktop-backend-ui
npm run build:prod
```

后端集成测试使用独立 H2 MySQL 兼容库和模拟 HTTP 上游，直接加载上述增量 SQL，不连接业务 MySQL。覆盖认证与权限、禁用 / 密码 / Key 失效、映射约束与脱敏、并发余额、幂等结算、失败与流式中断退款、免费 / 不限积分、缓存计费、Anthropic 转换及统计导出。MySQL 专用的日期函数在测试库中使用单独的测试别名。

桌面端在其各自工程执行 `mvn test`、`npm run build`；新增账号测试覆盖凭证加密恢复、退出清理、稳定模型 ID、只读模型和纯本地模式不连接平台。
