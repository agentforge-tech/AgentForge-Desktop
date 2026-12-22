# Changelog

所有对本项目的重要更改都将记录在此文件中。

本日志格式基于 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.0.0/)，
并且项目遵循 [语义化版本](https://semver.org/lang/zh-CN/)。

发布记录同步：

- GitHub Releases：https://github.com/agentforge-tech/AgentForge-Desktop/releases

# release_1.0.x

## Unreleased - 2026.12.13

状态：开发中 🚧

### Added

- [feat_1.0.x_4] 本地工作台定时任务能力：复用 `agentforge-service-schedule`（SQLite）接入调度内核，新增 `DesktopScheduleJobRunner`（阻塞执行本地 Agent，headless/BYPASS）、`ScheduledAgentRunService`（轮询消息终态与超时取消）、`DesktopScheduleStartupRunner`（启动补偿）、SQLite `Date` 类型处理器与 6 张调度表增量迁移；前端移植 `ScheduledTaskDialog`/`QuartzCronBuilder`，支持列表/新建编辑/冻结恢复/删除/运行记录/运行结果/重跑；接入 `agentforge-service-schedule-agent-tool`（JDK8 化、`AgentCapability`/`AgentCapabilityContribution` 能力 SPI、权限规则与审批描述注入）、`ai_agent_session.channel_type` 会话渠道类别（定时会话不进左侧列表）与 `DesktopScheduleRuntimeProperties`（`cleanupLeadMinutes=0`）
- [feat_1.0.x_4] 定时任务模型工作空间与系统代理优化：`ai_agent_task_shade` 去 `point_desc` 增 `task_conf`（增量 SQL 与前端 `taskConf` 传参），任务级可选 `modelId/workspaceId` 随 `task_conf` 透传 `ChatStreamRequest`（`WorkspacePicker` 选择与回显、显式工作空间覆盖既有会话绑定）；新增 `DesktopSystemProxySupport` 在启动前自动适配显式 JVM 参数/环境变量/macOS `scutil --proxy`/`useSystemProxies` 兜底并排除本地地址
- [docs_1.0.x_19] 定时任务与系统代理设计文档补充：新增《定时任务工具名与前端展示映射》《定时任务会话渠道类别设计实现》《默认后端启动后系统代理优化方案》，并在《AgentForge-Desktop定时任务集成设计方案》补充 `task_conf`、任务级模型/工作空间、系统代理适配章节与关键文件索引
- [feat_1.0.x_5] 本地工作台统一后台管理系统：新增 `agentforge-desktop-manage` 控制面与网关，覆盖账号登录（JWT 默认 1 天）、用户 API Key（仅存 hash、明文一次性展示）、模型分组/渠道/渠道模型映射、内置模型、积分账户与流水、OpenAI 兼容网关（流式/非流式、预扣+多退少补结算、`request_id` 幂等）；桌面端通过 `/open/v1/desktop/models` 拉取脱敏模型投影，`LOCAL` 自定义模型与 `PLATFORM` 内置模型双来源合并展示，并使用负数 ID 隔离
- [feat_1.0.x_5] 统一平台管控模型与开关配置：桌面端登录后按账号拉取模型投影并展示积分，内置模型统一经网关代发、上游密钥不下发；`agentforge.desktop.account.platform-enabled` 控制平台接入，关闭时前端不展示登录入口、接口按未启用处理；后台模型/渠道提供状态开关，内置模型支持免费、积分倍率、视觉/工具能力与标签配置
- [feat_1.0.x_5] 系统配置与积分换算中心：新增 `system_config` 系统参数表与增量 SQL，落地 `SystemConfig` 模块与 `PlatformConfigProvider`（读取优先级 DB > yaml > 代码默认、默认值兜底）；网关计费去除 `@Value`，改由 `IPlatformConfig` 动态读取 `platform.tokens-per-credit`；后台新增积分换算中心页面与导航入口，积分流水来源/类型改中文展示，模型分组新增查看渠道绑定弹窗
- [docs] 新增《快捷 Issue 创建与 Commit 规范》：沉淀一页式 Issue 结构、涉及方案与提交独立评论、gh/skill 快捷命令与 Commit 标题格式，并加入 CHANGELOG 同步要求
- [feat_1.0.x_6] 网关模型分组请求策略优化：新增 `CACHE_STICKY` 缓存亲和策略与 `GroupRouteStrategy` 枚举，按 `userId/会话信号` 生成亲和键，内存 L1 + MySQL `af_route_affinity` 持久化绑定（启动预热、60s 续期节流、过期清理、DB 降级）；渠道失败冷却 + 最多 3 次换道并条件删除绑定，后台分组页支持“缓存亲和”与渠道权重展示；网关新增 `[gateway][requestId=...] request.start/request.end` 日志，输出耗时/渠道/token/积分；新建渠道默认超时调整为 300000ms
- [feat_1.0.x_7] 网关上游协议策略化并接入 Xinference 渠道：新增 `gateway/upstream` 包，以 `UpstreamProtocol` 策略契约 + `OpenAiUpstreamProtocol` 默认模板收敛协议差异，`AnthropicUpstreamProtocol` 独立实现、`XinferenceUpstreamProtocol` 继承模板仅覆写 3 个钩子；`UpstreamProtocols` 注册表支持大小写/空白不敏感解析与未知协议兜底 OpenAI；`GatewayService` 与 `stream()` 移除全部 `isAnthropic` 分支，非流式统一为「先取 usage → 再归一 → 再校验 choices」；Xinference 请求侧同时下发 `reasoning_effort=off` 与 `chat_template_kwargs.enable_thinking=false`，响应侧在 `content` 为空时把 `reasoning_content` 归位（先统计字符再归位，计费口径不变）；渠道管理放开 `XINFERENCE` 协议白名单，连接测试注入关闭思考并归位响应正文，管理端协议下拉与展示改三值映射
- [docs] 新增《Xinference 协议支持与上游协议模板化设计》：沉淀策略 + 模板方法选型对比、协议契约与 `StreamChunk` 值对象、三协议差异矩阵、Xinference 双层关闭思考与五条归位边界、转发层改造不变量、失败分类与熔断语义、端到端时序与决策记录

### Changed

- [feat_1.0.x_7] 网关失败分类调整：`GatewayUpstreamException.Reason` 提升为 public 并新增 `isConfigurationError()`，鉴权失败/权限不足/模型或接口不存在/参数非法归为配置类错误；`ChannelSelector.onFailure` 增加 `configurationError` 维度，配置类错误不再触发渠道冷却（仍解除亲和绑定），避免「密钥配错 → 渠道熔断 → 后续 503 暂无可用渠道」把配置问题伪装成容量问题
- [feat_1.0.x_7] 修复网关流式结束帧被吞：原 `outgoing == null` 时直接 `continue` 跳过 `done` 判断，遇 Anthropic `message_stop` 这类「结束但无可转发内容」的帧会挂到超时并误判 `INCOMPLETE_STREAM`；改为先赋值 `done` 再判空，结束帧直接退出循环

### Fixed

- [feat_1.0.x_5] 修复 `GatewayService` `floorMod` 在 JDK8 下命中级联签名导致的 `NoSuchMethodError`；`PlatformErrors` 补充未处理异常日志

## v0.1.0 - 2026.11.01-2026.11.24

状态：开发中 🚧

### Added

- [feat_1.0.x_24] 任务看板卡片整卡可点与会话操作菜单：三栏（运行中 / 等待审批 / 已完成）卡片任意位置点击即进入会话（右下角「进入会话」改为纯视觉提示，支持 Enter/空格键盘进入）；卡片标题右侧悬浮或聚焦时展示与左栏一致的「…」下拉，提供打开文件夹、重命名、删除会话，命令统一复用 `handleSessionCommand`，删除成功后只做本地同步（三栏剔除、已完成分页偏移与计数回退），不整表刷新，避免把已翻页的「已完成」列表打回顶部
- [feat_1.0.x_15] 输入框权限模式切换：新增「默认权限 / 完全访问」入口与开关弹层，默认无背景仅悬浮或聚焦时展示，聊天请求新增 mode 字段并映射 PermissionMode.DEFAULT / BYPASS，运行时缓存按权限模式隔离，权限选择随会话上下文保存与恢复
- [feat_1.0.x_14] 会话上下文持久化与项目空间快捷新建：ai_agent_session 新增 context 字段及增量迁移，新增会话详情与 updateContext 接口；前端在模型切换、输入变化、资源增删、工作空间变化时防抖保存，打开会话恢复输入框、模型、工作空间与资源，切换会话前 flush 未保存内容；项目空间标题右侧新增圆形加号 SVG 入口，自动选中并展开对应空间且聚焦输入框
- [feat_1.0.x_13] 工作空间按路径导入：选择菜单新增「输入路径添加」，支持绝对路径、带引号路径、file:// 与 ~/ 路径，弹窗自动读取剪贴板并提供粘贴按钮，导入后复用已有工作空间并自动选中；Electron 新增剪贴板文本读取 IPC，后端工作空间导入接口统一路径归一化
- [feat_1.0.x_12] 任务列表运行态即时同步：发送后左侧会话立即展示运行中旋转图标，新会话创建后即时插入列表；新增异常问题记录，分析代理关闭后 JVM 固化的 SOCKS 配置导致全部模型请求失败
- [feat_1.0.x_10] 桌面端本地资源输入与模态识别：输入框支持图片、文件、文件夹内联资源 Chip 与类型标记，按光标位置原位插入，新增「+ → 上传文件 → 本地文件/本地文件夹」二级菜单，支持 Electron 原生选择、拖拽与粘贴；后端新增资源解析、prompt 标记替换、AgentAttachment 转换、DesktopLocalImageLoader、read_resource 工具与 ReadArtifactMiddleware 对接，模型配置支持显式视觉能力；新增 ai_agent_session_message.req 增量 SQL 与 req.rawMessage 历史回放，用户消息气泡按输入框资源位置原样渲染；补充本地资源输入与模态识别设计文档及资源解析、载荷路由单测
- [4585798] 桌面端打包配置统一与 macOS 窗口样式迭代：新增 scripts/conf/package.json 与 package-config.mjs 统一管理应用名称和图标，校验 PNG 格式与方形 512px 以上尺寸，打包脚本读取配置并向 electron-builder 注入 productName 与平台图标；macOS 启用 hiddenInset 标题栏，preload 暴露 platform，App 增加可拖拽标题栏与侧栏/聊天头部拖拽区；输入框模型选择重构为自定义展示区，显示模型名称与下拉箭头并新增 OpenAI 标识，优化模型字样与侧栏间距样式；后端 LocalRuntime 命令超时设为 5 分钟避免长时间阻塞，模型连通性测试补充产品 User-Agent 标识；新增前端打包配置设计文档并整理侧栏折叠与动态高度文档目录
- [e27d593] 聊天任务可断线重连续流与 Skill 管理迭代：聊天接口拆分为 submit/stream/stop/resume 任务化链路，新增基于 SQLite 的消息事件存储、增量序号与断线重连补流，前端统一 GET SSE 订阅并在会话切换、任务恢复时按 lastEventSeq 去重续流；新增全局 Skill 加载器、列表/导入/根目录接口及桌面端 Skill 工具，前端新增技能管理页支持文件夹与 ZIP 导入、拖拽上传和右键打开目录；设置抽屉模型配置新增复制入口，一键预填为新增表单并在名称追加（复制）标识；品牌图与 DeepSeek 模型标识改为 ESM 资源导入，新建任务与技能管理图标内联 SVG，修复打包后图标与模型 logo 不显示问题；构建脚本改用隔离 Maven settings 并跳过 SNAPSHOT 在线校验，降低私服不可达导致的打包失败；补充 Skill 实现方案、多栏折叠与动态高度等设计文档
- [4bd8f9f] 工具调用可读性优化：内置提示词要求每轮工具调用简述目的与用途并约束敏感信息；优雅模式为 Bash/Shell 等命令工具新增终端 SVG 图标，有 thought 时隐藏技术工具名并兼容双字段；新增本地工作台图标与工具名映射规范文档
- [3e9f372] 工作台工作空间与任务交互迭代：新增工作空间选择、创建导入、树形会话列表及打开重命名删除菜单；重构空间、置顶与普通任务独立折叠滚动和今日昨日分组，完善会话置顶与目录操作；优化输入框布局、模型切换及 DeepSeek 标识、模型连通性测试和追加消息展示，并补充工作空间设计方案
- [dabcee4] 工作空间后端能力迭代：新增工作空间表、创建导入重命名删除接口与会话绑定字段；首轮对话按默认时间目录或所选空间完成真实目录创建和运行时绑定；删除空间安全解绑会话并保留本地文件，补齐 Mapper、迁移脚本及绑定服务测试
- [0a1994a] 桌面端交互治理配套更新：构建脚本完善 Maven 参数与内置服务打包适配；README 补充追加指令、HITL、任务停止与多轮响应分层能力说明；新增对话交互、HITL 与停止机制实现文档，并同步桌面端设计索引和 embedded 本地调试流程
- [7093ecb] 工作台多轮交互迭代：新增执行中追加指令队列、AskUser 与权限审批 HITL 卡片及历史轨迹展示；同步停止与恢复状态交互，优化新建会话工作空间重置、底部提示居中和取消态展示；按 Agent Loop 将中间响应分层归档为过程节点，统一实时流与历史回放语义，并适配调试、发布两种渲染模式
- [ca853b6] 桌面端对话运行治理迭代：新增执行中用户消息追加的 SQLite 存储、状态流转、接口与 Middleware 消费链路；实现 AskUser/权限审批 HITL 快照持久化、恢复运行注册与 Shell 命令权限规则；完善会话 executionId 级停止、取消超时收口和状态迁移，补齐数据库增量脚本及停止映射、权限治理、中断编解码与存储测试
- [c4586b7] README 双语化与仓库元信息优化：默认 README 改为英文并重构为定位、特性、架构图、技术栈、仓库结构、环境要求、快速开始、配置数据路径、打包、数据库迁移与文档索引；新增 README.zh-CN.md 作为同步中文版并互相链接；README 补充 workspace 选择、HarnessAgent 运行时、内置提示词、日志与双平台产物校验等当前能力
- [0d2cb39] 桌面端 Harness 运行时与工作区迭代：后端运行时由 ReActAgent 切换为 HarnessAgent+LocalRuntime，聊天接口新增 projectPath 工作区选择与 executionId 级取消，内置系统提示词由 Desktop 规则、本机环境与工作区约束自动组装；配置拆分为 conf/config.json 与 conf/models.json 并自动迁移旧 config.json，协议处理器迁移至 service-protocal 依赖、移除本地 protocol 包，补齐 logback 统一日志与 SQLite 迁移台账说明；前端工作台新增工作空间选择、Agent 配置页与设置抽屉合并编辑、内置提示词只读展示、Markdown 代码块一键复制与模型密钥回显；构建脚本按 build/dev/package/verify/lib 分层重组并新增 doctor 环境体检；新增 WorkBuddy 文件写入实时流、日志统一管控、安装后初始化与 SQLite 增量迁移、快捷一键打包三端适配、desktop-dev embedded 等文档并同步 README
- [3ac8b5d] Agent 运行期交互能力迭代：新增执行中追加用户消息的 Middleware、存储与接口链路，补齐追加事件状态流转、会话持久化及调试/发布页展示；增加 AI 调用重试流式事件与前端提示，完善 ReAct 流式测试、MySQL/SQLite 增量脚本和运行配置分包；补充 Memory、Middleware、Tool SDK 文档及上下文压缩设计方案并同步 version-1.0 文档快照、RoadMap 与 CHANGELOG

### Changed

- [feat_1.0.x_12] 移除单条消息最多 5 个资源的限制；输入框含资源时增大行高，修复多行资源上下间距过紧
- [docs_1.0.x_11] README 中英文同步当前工作台能力：补充任务化流式与断线续流、本地资源原位输入与模态识别、read_resource、技能管理、显式视觉能力与工作空间底栏规则，并加入本地资源设计文档与 CHANGELOG 入口
- [feat_1.0.x_10] 输入区与会话列表统一为 760px 居中布局；工作空间底栏在新建会话时位于输入框下方、已有会话时位于输入框上方，两种状态保持相同高度与外角；非工作空间会话隐藏工作空间选择器与灰色底栏；`+` 按钮改为无边框透明样式，资源始终插入当前光标位置
- [4585798] 统一桌面端打包配置来源并优化 macOS 窗口与输入框模型选择交互
- [e27d593] 聊天流式消费由单次连接升级为任务化 submit/stream 与断线重连续流
- [3e9f372] 工作台会话列表按工作空间、置顶任务与日期分组重构
- [0d2cb39] 后端运行时收敛为 HarnessAgent + LocalRuntime，配置与构建脚本按运行职责重新分层

### Fixed

- [feat_1.0.x_23] 修复左栏会话被条数窗口截断导致历史会话不可见的问题：`sessionList` 接口 `limit` 缺省时返回该 Agent 全部非置顶会话（新增 `selectAllNormalList` 无 LIMIT 查询），左栏 `loadSessions` 改为不传 limit 拉全量，任务分组与工作空间分组完整展示历史会话，昨天及更早、工作空间下的会话不再被 30/50 条窗口挤掉；列表转为全量后把逐会话 `countBySessionId`/`selectLastMessageTime` 收敛为一条 `selectStatsGroupBySession` 分组统计，避免每 5 秒轮询退化为 N+1 查询；看板仍按显式 limit 50 取最近活跃任务
- [feat_1.0.x_22] 修复本地资源类型在输入框与历史消息中不一致的问题：资源取回时统一经主进程 `describe-resources` 读取真实元信息（目录、扩展名、大小），无扩展名的文件夹不再被当成普通文件；新增 `utils/resourceType.js` 与 `utils/resourceMeta.js` 收敛类型判定与字段归一化，输入框 Chip、用户消息气泡、历史回放与后端 `resolveType` 统一为「目录 → 扩展名 → 客户端声明 → file」口径；发送与追加前按真实类型改写标记，后端 prompt 中的 `[本地资源(type)]` 以解析结果为准，并兼容旧数据里 `.png` 记为 file、文件夹记为 file 等过期类型
- [feat_1.0.x_12] 修复输入框 Ctrl+A 全选删除资源后发送仍携带已删除资源的问题，输入与发送统一按草稿中实际存在的资源标记同步
- [feat_1.0.x_10] 修复文件夹资源选择后缺少可用上下文的问题：选择文件夹时附带目录概览，Agent 可继续通过 read_resource 深入读取；修复非工作空间会话仍展示工作空间入口的问题；资源插入改为严格跟随输入框光标，失效时退化为末尾插入
- [e27d593] 修复打包后图标与模型 logo 不显示问题
- [4585798] 修复 macOS 窗口样式与模型标识展示问题
