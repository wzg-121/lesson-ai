-- ============================================================
-- 教案文件上传 + AI 辅助解析模块  建表脚本
-- 目标库：MySQL 5.7 / 8.0
-- 执行：mysql -h 127.0.0.1 -P 3307 -u root -p < sql/schema.sql
-- ============================================================

CREATE DATABASE IF NOT EXISTS lesson_ai
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_general_ci;

USE lesson_ai;

DROP TABLE IF EXISTS lesson_parse_result;
DROP TABLE IF EXISTS lesson_file;

-- 文件基础信息
CREATE TABLE lesson_file
(
    id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    original_name VARCHAR(255) NOT NULL COMMENT '用户上传时的原始文件名',
    stored_path   VARCHAR(512) NOT NULL COMMENT '本地存储相对路径，如 202612/9f3c.pdf',
    file_type     VARCHAR(16)  NOT NULL COMMENT 'PDF / DOC / DOCX',
    file_size     BIGINT       NOT NULL COMMENT '字节数',
    uploader      VARCHAR(64)  NOT NULL COMMENT '上传人',
    status        VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/PARSING/SUCCESS/FAILED',
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_status (status),
    KEY idx_uploader (uploader),
    KEY idx_created_at (created_at)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='教案文件';

-- 解析结果，与 lesson_file 一对一
CREATE TABLE lesson_parse_result
(
    id         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    file_id    BIGINT       NOT NULL COMMENT 'lesson_file.id',
    title      VARCHAR(255)          DEFAULT NULL COMMENT '教案标题',
    grade      VARCHAR(32)           DEFAULT NULL COMMENT '年级',
    subject    VARCHAR(32)           DEFAULT NULL COMMENT '学科',
    objectives TEXT                  DEFAULT NULL COMMENT '教学目标，JSON 数组',
    keywords   VARCHAR(512)          DEFAULT NULL COMMENT '关键词，逗号分隔',
    summary    TEXT                  DEFAULT NULL COMMENT '摘要',
    model_name VARCHAR(64)           DEFAULT NULL COMMENT '模型名或 mock 标识',
    is_mock    TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '1=mock，0=真实模型',
    cost_ms    INT                   DEFAULT NULL COMMENT '解析耗时（毫秒）',
    error_msg  VARCHAR(1000)         DEFAULT NULL COMMENT '失败原因',
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_file_id (file_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='教案解析结果';
