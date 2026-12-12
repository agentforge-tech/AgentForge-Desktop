参考文档：https://www.yuque.com/changlu-azwmm/ondbyf/anrumkyi5k0ng2g9

后端文档访问地址：127.0.0.1:17543/doc.html

# 脚手架指南

## 前端脚手架

父工程：`agentforge-desktop-backend`。模块按职责划分，**只有 backend-server 提供启动入口，网关随后台同进程、同端口运行**。

```text
agentforge-desktop-manage/
├── agentforge-desktop-backend/
│   ├── agentforge-desktop-backend-sdk/    # 对外开放接口 SDK，供桌面端引用
│   ├── agentforge-desktop-backend-model/   # 模型路由、Token 计量、积分预扣与结算
│   ├── agentforge-desktop-gateway/        # /v1 协议入口、转发与协议转换
│   ├── agentforge-desktop-backend-server/ # 唯一启动入口、全部后台业务实现与持久化
│   ├── conf/                            # 统一运行配置
│   └── bin/                             # 统一构建部署脚本
└── agentforge-desktop-backend-ui/
```

依赖方向：`backend-server → gateway → backend-model`，`backend-server` 同时直接依赖 `backend-model`；`backend-sdk` 独立供外部使用。`backend-model` 不依赖网关或启动模块。网关仅通过 backend-model 中的 `IGatewayModelService`、`IGatewayBillingService` 调用后台能力；相应实现在 backend-model 的 `modules/gateway/service/impl` 中，后台仅提供 `modules/gateway/store` 数据访问适配。网关不单独部署。

技术栈：JDK 8 / Spring Boot 2.7.18 / MyBatis / MySQL 8。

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

项目模块：agentforge-desktop-backend（父工程：agentforge-desktop-backend-sdk 开放接口 SDK + agentforge-desktop-backend-server 核心服务）

技术栈：JDK17+springboot+springmvc+mybatis

说明：

1. 业务仍按 `modules/xxx` 分包：普通管理 Controller、业务 Service 接口和实现、领域对象、DAO 及 Mapper XML 统一放在 `backend-server`；模型路由与计费服务的接口、实现和快照 DTO 放在 `backend-model`。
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

后台各模块与桌面端统一使用 **Java 8 / Spring Boot 2.7** 运行时。

### 业务目录

各子模块保持 `src/main/java/com/agentforge/backend/modules/` 业务包名不变：

- `auth`：管理员 / 用户 JWT 登录和权限校验，复用用户、API Key 业务数据。
- `user`：账号创建、禁用、删除、密码重置；创建账号同时初始化积分账户和 API Key。
- `credit`：账户余额、不限积分、追加积分、积分流水与筛选分页。
- `group`：模型分组与轮询 / 优先级策略。
- `channel`：渠道、加密上游凭证、连通性测试和渠道模型映射。
- `model`：内置模型、计费参数、能力与脱敏投影。
- `apikey`：用户 Key 哈希、脱敏查询、生成 / 重置。
- `gateway`：gateway 模块负责 OpenAI 接口、上游转发和流式协议转换；backend-model 中的业务实现提供配置访问、usage 归一化、预扣退款与幂等结算；server 的数据适配类执行数据库操作，DAO 不进入模型业务或协议网关模块。
- `dashboard`：用量明细、统计聚合、趋势、Top 榜、用户下钻与 CSV 导出。

各业务按上述模块边界维护 controller / service / dao，Mapper XML 与 DAO 一同打入 server JAR。backend-model 不包含后台表对象或管理 Controller，通过数据访问端口与后台衔接。`common/platform` 仅放密码学、异常、白名单 CRUD 等通用基础设施，不承载业务流程。Controller 不直接访问 DAO。

前端 `src/api/<业务>/index.js` 分别封装请求，`src/views/<业务>/` 分别维护页面；账号积分弹窗位于 `views/users/components/`，通用表格、筛选和图表放在 `components/`。

### 初始化与启动

1. 首次安装时，执行 `20261210140000_user_model_credit.sql` 顶部的建库语句。默认库名为 `agentforge-desktop-manage`，MySQL 连接在 `conf/application.yaml` 中配置。已有部署可在本地覆盖文件中保留当前库名。
2. 本机执行增量 SQL：`cp bin/local/deploy.conf.example bin/local/deploy.conf` 填写数据库密码后运行 `./bin/local/upgrate-sql.sh`（可先 `--dry-run` 检查）；执行成功会归档到 `sql/local/`，详见 `bin/local/README.md`。
3. 在启动后端的环境中配置以下变量（生产环境推荐方式；主密钥必须跨重启保持一致）：

```bash
# 用 openssl rand -base64 32 生成并保存独立的 AES 主密钥。
export PLATFORM_MASTER_KEY='<32 字节随机值的 Base64>'
# 用另一个独立随机值作为 JWT 签名密钥，至少 32 个字符。
export PLATFORM_JWT_SECRET='<独立的随机签名密钥>'
export PLATFORM_ADMIN_PASSWORD='<至少 8 字符、不超过 72 字节的密码>'
```

服务端密钥统一通过 Spring 配置读取：`conf/application.yaml` 可选导入 `conf/application-local.yaml`（已加入 Git 忽略），本机可在该文件配置 `platform.master-key`、`platform.jwt-secret`；也可通过上面的环境变量注入。缺少合法配置时拒绝启动，不再自动生成密钥或读写 `conf/secrets.properties`。

已有环境升级时，将原 `conf/secrets.properties` 中的两项密钥一次性迁移到本地 YAML 或环境变量，保持渠道密文可解密、既有 JWT 可验证；不要重新生成替换。运行时不再读取原 properties 文件。

初始化 SQL 提供两个测试账号，管理员为 `admin / admin`，普通用户为 `user / 123456`。部署到正式环境时，请在用户管理中重置这两个密码。对于旧版数据库，启动时仍可用 `PLATFORM_ADMIN_PASSWORD` 创建管理员或初始化待设置的管理员密码。已有密码会保留。密码重置后，已有 JWT 可继续使用至过期。禁用或删除账号会阻止后续鉴权。

后端按原脚手架脚本启动，默认端口 `17543`；本地前端在 `agentforge-desktop-backend-ui` 执行 `npm run dev`，`/admin/api` 经 Vite 代理访问后端。生产 `npm run build:prod` 的 `dist/` 放到 `conf/static/`，API 默认同源；可用 `VITE_API_URL` 覆盖。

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

### 构建与验证

在父工程目录执行：

```bash
# 构建并打包全部模块；历史集成测试尚有失效接口引用，暂不参与打包
mvn clean package -Dmaven.test.skip=true

# 定向回归：包含字段注入、鉴权、VO、计费、SSE 与 CSV 等 12 项用例
mvn -pl agentforge-desktop-backend-server -am -Pmodule-regression test
```

唯一启动类仍为 `com.agentforge.backend.AgentForgeBackendServerApplication`，在 `agentforge-desktop-backend-server` 中运行。启动后后台 `/admin/api/*`、桌面 `/open/v1/*` 和网关 `/v1/*` 共用 `17543` 端口及同一套配置、数据库。

部署产物在 `agentforge-desktop-backend-server/target/agentforge-desktop-backend-server/agentforge-desktop-backend-server/`，其中 `business/` 为启动 JAR，`lib/` 包含 backend-model、gateway 和第三方依赖。部署时需要同时带上完整的 `lib/`。

`module-regression` 仅选择已迁移的 `regression` 测试包，不代表历史 `PlatformFlowTest` 已修复；完整 `mvn test` 仍待同步旧接口后恢复。
