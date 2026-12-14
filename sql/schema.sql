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

-- Excel 结构化存储，对应 spec: .scratch/excel-ingestion/spec.md，决策见 ADR-0009。
-- 本库只存工作表与列的元数据；规整工作表的数据在 know_tabular 库中各自成为一张物理表。
CREATE TABLE IF NOT EXISTS `excel_sheet` (
    `id`            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `document_id`   BIGINT       NOT NULL COMMENT '所属文档',
    `sheet_index`   INT          NOT NULL COMMENT '工作表在工作簿中的序号，从 0 起',
    `sheet_name`    VARCHAR(255) NOT NULL COMMENT '工作表名',
    `table_name`    VARCHAR(64)  NULL COMMENT 'know_tabular 中的物理表名 x{documentId}s{sheetIndex}，失败时为空',
    `status`        VARCHAR(16)  NOT NULL COMMENT 'READY / FAILED',
    `row_count`     INT          NOT NULL DEFAULT 0 COMMENT '写入记录数；失败时为已写入行数',
    `column_count`  INT          NOT NULL DEFAULT 0 COMMENT '列数',
    `header_row_no` INT          NULL COMMENT '判定出的表头行号，从 1 起；判定失败时为空',
    `evidence`      VARCHAR(512) NULL COMMENT '判定依据或失败原因码及其样本，如 FORMAT_UNKNOWN',
    `created_at`    DATETIME(3)  NOT NULL COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_document_sheet` (`document_id`, `sheet_index`),
    KEY `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Excel 工作表与结构化状态';

-- format_available 是格式兜底的唯一依据：格式读不到时百分比会退化为小数、日期会退化为序列号，
-- 服务据此拒收单位不可判定的工作表，详见 spec 的 FORMAT_UNKNOWN 规则。
CREATE TABLE IF NOT EXISTS `excel_column` (
    `id`               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `sheet_id`         BIGINT       NOT NULL COMMENT '所属工作表',
    `column_key`       VARCHAR(16)  NOT NULL COMMENT '物理列名 c1..cN',
    `column_index`     INT          NOT NULL COMMENT '工作表内列序，从 0 起',
    `original_name`    VARCHAR(255) NULL COMMENT '表头单元格原文，空表头为 NULL',
    `inferred_type`    VARCHAR(16)  NOT NULL COMMENT 'NUMBER / DATE / TEXT',
    `unit`             VARCHAR(32)  NULL COMMENT '从列名括号内提取的单位，如 万元',
    `format_string`    VARCHAR(128) NULL COMMENT '单元格数字格式串，读不到时为空',
    `format_available` TINYINT(1)   NOT NULL COMMENT '是否读到格式信息；false 时百分比与日期已失真',
    `sample_values`    VARCHAR(512) NULL COMMENT '前若干行样例，逗号分隔，供生成 SQL 时提示列含义',
    `created_at`       DATETIME(3)  NOT NULL COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_sheet_column` (`sheet_id`, `column_index`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Excel 列元数据';

-- 结构化表专用库：物理表由应用在摄取时按 x{documentId}s{sheetIndex} 建，此处只建库。
-- 只读账号（仅本库 SELECT）由维护者单独创建，密码不入仓库。
CREATE DATABASE IF NOT EXISTS `know_tabular`
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_0900_ai_ci;
