-- 建库与文档表 DDL，由维护者手动执行。
-- 对应 spec: .scratch/document-upload/spec.md

CREATE DATABASE IF NOT EXISTS `know`
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_0900_ai_ci;

USE `know`;

-- 对象键含 documentId，需在写 MinIO 前取得 id；仍由数据库自增分配，不使用雪花算法。
CREATE TABLE IF NOT EXISTS `document_id_seq` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '分配出的文档 ID',
    PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='文档 ID 分配器';

CREATE TABLE IF NOT EXISTS `document` (
    `id`                   BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键，对外 documentId',
    `upload_user_id`       BIGINT NULL COMMENT '上传用户ID，鉴权切片落地后填充',
    `original_filename`    VARCHAR(255) NOT NULL COMMENT '原始文件名',
    `object_key`           VARCHAR(512) NOT NULL COMMENT '原件对象键：documents/{id}/{清洗后文件名}',
    `converted_object_key` VARCHAR(512) NULL COMMENT '转换产物对象键，转换切片落地后填充',
    `content_type`         VARCHAR(127) NOT NULL COMMENT 'MIME 类型',
    `extension`            VARCHAR(16) NOT NULL COMMENT '小写扩展名，不带点',
    `size_bytes`           BIGINT NOT NULL COMMENT '文件字节数',
    `status`               VARCHAR(32) NOT NULL COMMENT 'INIT / UPLOADED / CONVERTED / CHUNKED / VECTOR_STORED',
    `created_at`           DATETIME(3) NOT NULL COMMENT '创建时间',
    `updated_at`           DATETIME(3) NOT NULL COMMENT '状态变更时间',
    PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='文档';

-- 分块表，对应 spec: .scratch/document-chunking/spec.md，决策见 ADR-0007。
-- 父块（SECTION）与叶子块（LEAF）同表：被切开的章节额外存一行完整正文的父块，
-- 叶子块通过 parent_id 指回它；只有叶子块会进入向量索引。
CREATE TABLE IF NOT EXISTS `document_chunk` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键，同时用作向量索引的文档 _id',
    `document_id`  BIGINT       NOT NULL COMMENT '所属文档',
    `parent_id`    BIGINT       NULL COMMENT '父块 id，仅被切开的叶子块指向 SECTION 块',
    `chunk_level`  VARCHAR(16)  NOT NULL COMMENT 'SECTION / LEAF',
    `chunk_type`   VARCHAR(16)  NOT NULL COMMENT 'TEXT / TABLE / IMAGE / CODE',
    `ordinal`      INT          NOT NULL COMMENT '文档内顺序，从 0 起；父块占一个号，其叶子紧随其后',
    `section_path` VARCHAR(512) NOT NULL COMMENT '标题路径，如 第3章 > 3.2 安装；首个标题前的内容记为 (前言)',
    `content`      MEDIUMTEXT   NOT NULL COMMENT '块正文，保留图片引用等原始 Markdown',
    `char_count`   INT          NOT NULL COMMENT '正文的 Unicode 码点数',
    `content_hash` CHAR(64)     NOT NULL COMMENT '正文 SHA-256，用于重跑对账与将来跳过重嵌',
    `created_at`   DATETIME(3)  NOT NULL COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `idx_document_ordinal` (`document_id`, `ordinal`),
    KEY `idx_parent` (`parent_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='文档分块';
