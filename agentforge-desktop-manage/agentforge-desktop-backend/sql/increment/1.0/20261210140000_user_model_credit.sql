-- MySQL 8.0; run once on an empty database.
-- 建库后通过 MySQL 客户端或升级脚本选中目标库，再执行后续建表语句。
/*!80000 CREATE DATABASE IF NOT EXISTS `agentforge-desktop-manage`
  DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci */;

-- 1) 用户账号（只存身份，积分见 af_user_credit）
CREATE TABLE af_user (
                         id             BIGINT PRIMARY KEY AUTO_INCREMENT,
                         username       VARCHAR(100) NOT NULL,
                         password_hash  VARCHAR(100) NOT NULL,
                         display_name   VARCHAR(100) DEFAULT '',
                         status         VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE', -- ACTIVE / DISABLED
                         remark         VARCHAR(500) DEFAULT '',
                         create_time    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                         update_time    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                         is_deleted     TINYINT NOT NULL DEFAULT 0,
                         UNIQUE KEY uk_user_username (username, is_deleted)
);

-- 2) 用户积分账户（1:1 user，计费热路径只碰这张表）
CREATE TABLE af_user_credit (
                                id               BIGINT PRIMARY KEY AUTO_INCREMENT,
                                user_id          BIGINT NOT NULL,
                                credits_balance  DECIMAL(20,4) NOT NULL DEFAULT 0,   -- 当前可用积分；0=无额度
                                unlimited        TINYINT NOT NULL DEFAULT 0,          -- 1=不限积分（跳过预扣）
                                create_time      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                update_time      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                                is_deleted       TINYINT NOT NULL DEFAULT 0,
                                UNIQUE KEY uk_user_credit_user (user_id, is_deleted)
);

-- 3) 积分流水（记录产生即增加或消耗）
CREATE TABLE af_credit_record (
                                  id             BIGINT PRIMARY KEY AUTO_INCREMENT,
                                  user_id        BIGINT NOT NULL,
                                  change_credits DECIMAL(20,4) NOT NULL,             -- 正=增加，负=消耗
                                  type           VARCHAR(20) NOT NULL,                -- ADD / CONSUME / ADJUST
                                  source         VARCHAR(20) NOT NULL,                -- BASE/DAILY_FREE/ACTIVITY/PROMO/COMPENSATE/ADMIN/RECHARGE/USAGE
                                  request_id     VARCHAR(64) NULL,                    -- 消耗=网关 request_id（唯一幂等）
                                  remark         VARCHAR(500) DEFAULT '',
                                  create_time    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                  UNIQUE KEY uk_credit_record_request (request_id),   -- MySQL 允许多个 NULL
                                  KEY idx_credit_record_user_time (user_id, create_time)
);

-- 4) 模型分组（路由分组）
CREATE TABLE af_group (
                          id          BIGINT PRIMARY KEY AUTO_INCREMENT,
                          name        VARCHAR(100) NOT NULL,
                          strategy    TINYINT NOT NULL DEFAULT 2,             -- 1=PRIORITY / 2=ROUND_ROBIN(默认)
                          status      VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
                          remark      VARCHAR(500) DEFAULT '',
                          create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                          update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                          is_deleted  TINYINT NOT NULL DEFAULT 0,
                          UNIQUE KEY uk_group_name (name, is_deleted)
);

-- 5) 模型渠道（归属分组）
CREATE TABLE af_channel (
                            id             BIGINT PRIMARY KEY AUTO_INCREMENT,
                            group_id       BIGINT NOT NULL,
                            name           VARCHAR(100) NOT NULL,
                            provider       VARCHAR(50)  NOT NULL,               -- 展示/备注用，不参与协议判断
                            protocol       VARCHAR(20)  NOT NULL DEFAULT 'OPENAI', -- OPENAI / ANTHROPIC
                            base_url       VARCHAR(500) NOT NULL,               -- 不下发
                            api_key_cipher TEXT         NOT NULL,               -- AES-GCM
                            timeout_ms     INT          NOT NULL DEFAULT 120000,
                            max_retries    INT          NOT NULL DEFAULT 0,
                            priority       INT          NOT NULL DEFAULT 50,
                            weight         INT          NOT NULL DEFAULT 1,
                            status         VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
                            remark         VARCHAR(500) DEFAULT '',
                            create_time    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            update_time    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                            is_deleted     TINYINT NOT NULL DEFAULT 0,
                            KEY idx_channel_group (group_id)
);

-- 6) 渠道模型映射（用时把对外 code 映射到该渠道真实模型名）
CREATE TABLE af_channel_model (
                                  id                  BIGINT PRIMARY KEY AUTO_INCREMENT,
                                  channel_id          BIGINT NOT NULL,
                                  model_code          VARCHAR(100) NOT NULL,          -- 对应 af_model.mode_code
                                  upstream_model_name VARCHAR(100) NOT NULL,          -- 该渠道真实模型名
                                  enabled             TINYINT NOT NULL DEFAULT 1,
                                  create_time         DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                  update_time         DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                                  UNIQUE KEY uk_channel_model (channel_id, model_code),
                                  KEY idx_channel_model_code (model_code)
);

-- 7) 内置模型（挂分组；一个分组可有多个）
CREATE TABLE af_model (
                          id                  BIGINT PRIMARY KEY AUTO_INCREMENT,
                          group_id            BIGINT NOT NULL,
                          mode_code           VARCHAR(100) NOT NULL,          -- 对外编码（客户端传这个）
                          display_name        VARCHAR(100) NOT NULL,
                          free                TINYINT NOT NULL DEFAULT 0,      -- 1=免费：不扣积分
                          input_price         DECIMAL(20,10) NOT NULL DEFAULT 0,  -- 每 1K 非缓存输入（成本统计）
                          cached_input_price  DECIMAL(20,10) NOT NULL DEFAULT 0,
                          cache_creation_price DECIMAL(20,10) NOT NULL DEFAULT 0, -- 缓存写入（Anthropic cache_creation）
                          output_price        DECIMAL(20,10) NOT NULL DEFAULT 0,
                          cache_ratio         DECIMAL(6,4) NOT NULL DEFAULT 1.0,  -- 缓存计费系数(1.0/0.5)
                          credit_multiplier   DECIMAL(10,4) NOT NULL DEFAULT 1.0, -- 积分倍率
                          supports_image      TINYINT NOT NULL DEFAULT 0,
                          supports_tool       TINYINT NOT NULL DEFAULT 0,
                          tags                VARCHAR(200) DEFAULT '',
                          sort                INT NOT NULL DEFAULT 0,
                          status              VARCHAR(20) NOT NULL DEFAULT 'ACTIVE', -- ACTIVE / OFFLINE
                          remark              VARCHAR(500) DEFAULT '',
                          create_time         DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                          update_time         DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                          is_deleted          TINYINT NOT NULL DEFAULT 0,
                          UNIQUE KEY uk_model_code (mode_code, is_deleted),
                          KEY idx_model_group (group_id)
);

-- 8) 用户 API Key（绑定账户；只存哈希）
CREATE TABLE af_api_key (
                            id           BIGINT PRIMARY KEY AUTO_INCREMENT,
                            user_id      BIGINT NOT NULL,
                            name         VARCHAR(100) NOT NULL DEFAULT 'default',
                            key_prefix   VARCHAR(16)  NOT NULL,
                            key_hash     VARCHAR(128) NOT NULL,               -- SHA-256(key)
                            status       VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
                            last_used_at DATETIME NULL,
                            create_time  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            update_time  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                            UNIQUE KEY uk_api_key_hash (key_hash),
                            UNIQUE KEY uk_api_key_user (user_id)          -- v1 每账号一把；重置时原地更新哈希
);

-- 9) 用量明细（只追加，网关写入，request_id 唯一幂等）
CREATE TABLE af_usage_log (
                              id                    BIGINT PRIMARY KEY AUTO_INCREMENT,
                              request_id            VARCHAR(64) NOT NULL,
                              user_id               BIGINT NOT NULL,
                              model_id              BIGINT NOT NULL,
                              group_id              BIGINT NOT NULL,
                              channel_id            BIGINT NOT NULL,
                              model_code            VARCHAR(100) NOT NULL,
                              input_tokens          INT NOT NULL DEFAULT 0,     -- 总输入（含缓存）
                              cached_tokens         INT NOT NULL DEFAULT 0,     -- 缓存命中读取
                              cache_creation_tokens INT NOT NULL DEFAULT 0,     -- 缓存写入（Anthropic）
                              output_tokens         INT NOT NULL DEFAULT 0,
                              reasoning_tokens      INT NOT NULL DEFAULT 0,
                              total_tokens          INT NOT NULL DEFAULT 0,
                              is_free               TINYINT NOT NULL DEFAULT 0, -- pricing snapshot for free-call share
                              billed_tokens         INT NOT NULL DEFAULT 0,     -- 计费 token（免费=0）
                              credit_multiplier     DECIMAL(10,4) NOT NULL DEFAULT 1.0,
                              credits               DECIMAL(20,4) NOT NULL DEFAULT 0, -- 参考消耗（按 token×倍率算）
                              credits_charged       DECIMAL(20,4) NOT NULL DEFAULT 0, -- 实际扣减（free/unlimited=0）
                              cost                  DECIMAL(20,10) NOT NULL DEFAULT 0,
                              estimated             TINYINT NOT NULL DEFAULT 0,
                              status                VARCHAR(20) NOT NULL DEFAULT 'SUCCESS',
                              latency_ms            INT NOT NULL DEFAULT 0,
                              http_status           INT NOT NULL DEFAULT 0,
                              stream                TINYINT NOT NULL DEFAULT 0,
                              upstream_request_id   VARCHAR(128) DEFAULT NULL,
                              error_msg             VARCHAR(500) DEFAULT NULL,
                              create_time           DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                              UNIQUE KEY uk_request_id (request_id),
                              KEY idx_usage_time (create_time),
                              KEY idx_usage_user_time (user_id, create_time),
                              KEY idx_usage_model_time (model_id, create_time)
);

-- 初始测试账号：密码以 BCrypt 哈希写入。
INSERT INTO af_user (username, password_hash, display_name)
VALUES ('admin', '$2y$10$rPfQGFVjdbttoHipi36JoOfGekRLSJDm5b93vcuGK67od5T4RAyj6', '系统管理员'),
       ('user', '$2y$10$066sELTLh.Wb788lXrJGj.ZtGxP4Bwsuruo1TH0AhlI9JS4UremPW', '普通用户');

-- 初始化账号列表和登录会读取的积分账户，初始积分为 0。
INSERT INTO af_user_credit (user_id)
SELECT id FROM af_user WHERE username IN ('admin', 'user') AND is_deleted = 0;
