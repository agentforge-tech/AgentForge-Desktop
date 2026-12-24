-- 网关失败明细与熔断配置：
-- 1) af_usage_log 增加 log_info，失败请求也落用量明细（status=FAILED）并保留上游响应片段；
-- 2) af_system_config 增加渠道熔断冷却时长配置，0 表示失败不熔断。
-- 本文件是本次唯一新增的增量 SQL，不修改历史增量脚本。

DROP PROCEDURE IF EXISTS `af_add_usage_log_info`;

DELIMITER $$
CREATE PROCEDURE `af_add_usage_log_info`()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'af_usage_log'
          AND COLUMN_NAME = 'log_info'
    ) THEN
        ALTER TABLE `af_usage_log`
            ADD COLUMN `log_info` VARCHAR(4096) NULL DEFAULT NULL
            COMMENT '失败详情：reason/attempts/upstreamStatus/upstreamSnapshot，结合request_id追溯网关日志'
            AFTER `error_msg`;
    END IF;
    -- 失败请求需要按状态过滤统计，补充状态索引（若不存在）
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'af_usage_log'
          AND INDEX_NAME = 'idx_usage_status_time'
    ) THEN
        ALTER TABLE `af_usage_log`
            ADD INDEX `idx_usage_status_time` (`status`, `create_time`);
    END IF;
END$$
DELIMITER ;

CALL `af_add_usage_log_info`();
DROP PROCEDURE IF EXISTS `af_add_usage_log_info`;

-- 网关渠道熔断冷却时长配置：0 = 失败不熔断（适合单渠道分组，避免渠道健康却被自家熔断打挂整组）
INSERT INTO af_system_config
  (config_key, config_value, value_type, display_name, description, default_value, sort)
SELECT 'gateway.channel-cooldown-ms', '30000', 'NUMBER', '渠道熔断冷却(毫秒)',
       '渠道失败后熔断冷却时长（毫秒）：0 表示失败不熔断，适合单渠道分组；配置类/请求级错误始终不熔断', '30000', 20
WHERE NOT EXISTS (
  SELECT 1 FROM af_system_config WHERE config_key = 'gateway.channel-cooldown-ms' AND is_deleted = 0
);
