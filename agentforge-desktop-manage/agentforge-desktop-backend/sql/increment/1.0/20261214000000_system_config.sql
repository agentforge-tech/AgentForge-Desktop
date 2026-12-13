-- 系统配置表：运行时可调的键值配置，按 value_type 解析，支持后台可视化维护。
-- 设计文档：docs/桌面版agent工作台设计实现/研发文档/核心后台管理系统设计/系统配置管控设计.md

CREATE TABLE af_system_config (
  id            BIGINT PRIMARY KEY AUTO_INCREMENT,
  config_key    VARCHAR(100)  NOT NULL,                  -- 唯一键，如 platform.tokens-per-credit
  config_value  VARCHAR(2000) NOT NULL,                  -- 统一存字符串，按 value_type 解释
  value_type    VARCHAR(20)   NOT NULL DEFAULT 'STRING', -- STRING / NUMBER / BOOLEAN / JSON
  display_name  VARCHAR(100)  NOT NULL DEFAULT '',       -- 后台展示名
  description   VARCHAR(500)  DEFAULT '',                -- 说明 / 单位
  default_value VARCHAR(500)  DEFAULT '',                -- 配置缺失或非法时的兜底值
  editable      TINYINT NOT NULL DEFAULT 1,              -- 1=允许后台修改，0=只读（如内置项）
  is_sensitive  TINYINT NOT NULL DEFAULT 0,              -- 1=敏感项，后台掩码展示
  sort          INT NOT NULL DEFAULT 0,                  -- 列表稳定排序
  create_time   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  is_deleted    TINYINT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_system_config_key (config_key, is_deleted)
);

INSERT INTO af_system_config
  (config_key, config_value, value_type, display_name, description, default_value, sort)
VALUES
  ('platform.tokens-per-credit', '5200', 'NUMBER', '积分兑换率',
   '多少计费 token 折算 1 积分，必须为正数（单位：token/积分）', '5200', 10);
