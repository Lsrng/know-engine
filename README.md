# know-engine

基于 Spring Boot + LangChain4j 的企业知识管理与智能问答项目。当前已打通企业资料的**上传 → 转换 → 分块 → 向量存储**摄取链路，并提供同步问答与受控 Text-to-SQL 表格问答接口。

- 文档支持 `pdf`、`doc`、`docx`、`xls`、`xlsx`、`txt`、`md`，上传后异步转换、分块并写入 Elasticsearch。
- 普通文档转成 Markdown；Excel 的规整工作表会被结构化复制到 MySQL 的 `know_tabular` 库，并生成表结构摘要 Markdown 供分块与向量存储。
- 表格问答接口按问题挑选候选工作表，由模型生成单条 SELECT，经 AST 校验后交给独立只读数据源执行。

## 技术栈

| 项目 | 版本 / 说明 |
| --- | --- |
| Java | 17 |
| Spring Boot | 4.2.0 |
| LangChain4j | 1.24.1（Spring Boot 4 starter `1.24.1-beta34`） |
| MyBatis-Plus | 3.5.19 |
| MySQL | 8.x；业务库 `know`，结构化表库 `know_tabular` |
| MinIO | 原件与转换产物对象存储 |
| Elasticsearch | `9.4.10` 单节点，索引 `know_chunks`，中文分词使用 IK |
| Jina Embeddings | `jina-embeddings-v5-omni-small`，1024 维 |
| Apache Fesod | `fesod-sheet` `2.0.1-incubating`，流式读取 Excel |
| JSqlParser | `5.1`，表格问答 SQL AST 校验 |
| 构建工具 | Maven |
| groupId / artifactId | `cn.gzhu` / `know` |

## 目录结构

```text
know-engine/
├── pom.xml
├── .gitignore
├── docs/adr/                          # 架构决策记录
├── sql/schema.sql                     # 手动执行的建库建表 DDL
├── .scratch/                          # 各切片的 spec 与工单
│   ├── chat-skeleton/
│   ├── document-upload/
│   ├── document-conversion/
│   ├── document-chunking/
│   ├── vector-storage/
│   └── excel-ingestion/
└── src/
    ├── main/
    │   ├── java/cn/gzhu/know/
    │   │   ├── KnowApplication.java
    │   │   ├── chat/                  # 同步问答 Assistant / Controller / DTO
    │   │   ├── chunk/                 # Markdown 分块与 chunk 元数据落库
    │   │   ├── config/                # 全局异常处理
    │   │   ├── conversion/            # 转换编排、MinerU / Tika 转换器
    │   │   ├── document/              # 上传接口、文档元数据、MinIO 适配
    │   │   ├── excel/                 # Excel 规整表解析、结构化落库与摘要 Markdown
    │   │   ├── tabular/               # 受控 Text-to-SQL 表格问答
    │   │   └── vector/                # Jina 嵌入与 Elasticsearch 向量存储
    │   └── resources/
    │       ├── application.yaml       # 本地配置，不提交
    │       ├── application.example.yaml
    │       └── static/index.html      # 文档管理页面（上传、列表与删除）
    └── test/
        └── java/cn/gzhu/know/         # 单元测试与基于 H2 的链路测试
```

## 接口

### 同步问答

`POST /api/chat`

```bash
curl -X POST http://localhost:8080/api/chat \
  -H 'Content-Type: application/json' \
  -d '{"question":"LangChain4j 是什么？"}'
```

成功响应形如 `{"answer":"..."}`。

### 上传文档

`POST /api/documents`，`multipart/form-data` 字段名固定为 `file`，单文件不超过 50MB，扩展名与 `Content-Type` 必须一致。

```bash
curl -F 'file=@/path/to/report.pdf;type=application/pdf' http://localhost:8080/api/documents
```

成功响应形如 `{"documentId":1,"status":"UPLOADED"}`。后续转换、分块与向量存储由事件异步推进，文档状态依次为 `UPLOADED → CONVERTED → CHUNKED → VECTOR_STORED`。

### 表格问答

`POST /api/tabular/query`

```bash
curl -X POST http://localhost:8080/api/tabular/query \
  -H 'Content-Type: application/json' \
  -d '{"question":"华东区 2024 年 Q3 销售额多少"}'
```

响应结构：

```json
{
  "answer": "查询到一行，华东区销售额为 1234 万元。",
  "sql": "SELECT c1, c2 FROM x1s0",
  "columns": ["c1", "c2"],
  "rows": [["华东", "1234"]],
  "rowCount": 1,
  "truncated": false,
  "tables": ["x1s0"]
}
```

- 只选择 `excel_sheet.status='READY'` 且表名或列原名与问题存在字面重叠的工作表，最多 5 张候选表。
- SQL 经 JSqlParser 校验：只允许单条 `SELECT`、表名命中候选表白名单、禁止系统库与 `INTO OUTFILE`、禁止多语句。
- 查询走独立只读数据源 `tabular.ro.*`，结果强制外层 `LIMIT 200`，会话超时 3000ms。
- 无候选表时回答"未找到可回答该问题的表格"；校验失败、执行异常或 0 行时回答"未查询到匹配数据"，并回传 `sql` 供人工核对。
- 结果不超过 50 行时由模型生成一句说明；超过 50 行只返回表格与行数说明。

## 本地运行

环境要求：JDK 17、Maven 3.x、MySQL 8、MinIO、Elasticsearch；按需配置 MinerU 与 Jina。需要设置的主要环境变量：

| 环境变量 | 用途 |
| --- | --- |
| `DASHSCOPE_API_KEY` | 大模型 API Key（`/api/chat`、SQL 生成与结果说明） |
| `MYSQL_HOST` / `MYSQL_PORT` / `MYSQL_USER` / `MYSQL_PASSWORD` | MySQL 连接；主账号需能读写 `know` 库，并对 `know_tabular` 库具备建表与读写权限 |
| `TABULAR_RO_USER` / `TABULAR_RO_PASSWORD` | 表格问答只读账号，仅对 `know_tabular` 库有 `SELECT` 权限 |
| `MINIO_ACCESS_KEY` / `MINIO_SECRET_KEY` | MinIO 凭据；`MINIO_ENDPOINT`、`MINIO_BUCKET` 可选 |
| `ELASTICSEARCH_PASSWORD` | Elasticsearch 密码；`ELASTICSEARCH_URL`、`ELASTICSEARCH_USERNAME`、`ELASTICSEARCH_INDEX` 可选 |
| `JINA_API_KEY` | Jina 嵌入模型 Key，向量存储阶段需要 |
| `MINERU_API_TOKEN` | MinerU token，`pdf` / `doc` / `docx` 转换需要 |
| `CONVERSION_ENGINE` | 转换引擎，`mineru`（默认）或 `tika` |
| `EXCEL_MAX_ROWS` / `EXCEL_MAX_COLUMNS` | 单工作表阈值，默认 `50000` 行 / `40` 列 |

先手动执行建表脚本（应用不会自动建表，也不引入迁移工具）：

```bash
mysql -h "$MYSQL_HOST" -P "$MYSQL_PORT" -u "$MYSQL_USER" -p < sql/schema.sql
```

该脚本会创建 `know` 与 `know_tabular` 两个库、文档表、分块表以及 Excel 的 `excel_sheet` / `excel_column` 元数据表。请另外手动创建表格问答只读账号，仅授予其对 `know_tabular` 的 `SELECT` 权限。

然后启动应用：

```bash
mvn spring-boot:run
```

启动后浏览器打开 `http://localhost:8080/` 使用文档管理页面（上传、列表与删除），或直接调用上面的 API。Elasticsearch 索引在启动时幂等初始化；MinIO bucket 在启动时检查并幂等创建。若外部依赖暂不可用，应用仍可启动，失败会记录日志。

打包后运行：

```bash
mvn package
java -jar target/know-0.0.1-SNAPSHOT.jar
```

## 转换与处理规则

- `md` / `txt` 原样视为已转换，不调用外部引擎。
- `pdf` / `doc` / `docx` 默认由 MinerU 转换，并保留 Markdown 引用的图片资产到 `converted/{id}/images/`；`conversion.engine=tika` 可切换为本地 Tika 引擎做对比验证，切换需重启应用。PDF 超过 200 页时按 `/Type /Page` 标记做阈值判断并按页码拆分提交，`doc` / `docx` 不做分页拆分。
- `xls` / `xlsx` 不上 MinerU：逐张工作表流式读取，第一遍前 100 行判定表头与列类型，第二遍写入 `know_tabular.x{documentId}s{sheetIndex}`；所有列以 `TEXT` 存显示文本。定不出表头、列类型不一致、格式不可判定、超限或空表的工作表记为 `FAILED`，不影响同文档其他工作表；所有工作表都失败时文档保持 `UPLOADED`。
- 工作表转成物理表后，同一份数据另生成 `converted/{id}/excel.md` 表结构摘要，走现有分块与向量存储。
- 摘要 Markdown 只做目录定位，不参与表格问答的数值计算；表格问答通过受控 Text-to-SQL 查询物理表。

## 配置说明

`src/main/resources/application.yaml` 已在 `.gitignore` 中，不会提交到仓库。首次拉取代码后请以 `src/main/resources/application.example.yaml` 为模板复制为 `application.yaml`，并通过环境变量注入数据库、MinIO、Elasticsearch、Jina、MinerU 与模型凭据，不要将真实密码写入仓库。

模型相关配置示例：

```yaml
langchain4j:
  open-ai:
    chat-model:
      api-key: ${DASHSCOPE_API_KEY}
      model-name: deepseek-v4.1-flash
      base-url: https://dashscope.aliyuncs.com/compatible-mode/v1
      timeout: 60s
```

Excel 与表格问答相关配置：

```yaml
excel:
  max-rows: ${EXCEL_MAX_ROWS:50000}
  max-columns: ${EXCEL_MAX_COLUMNS:40}

tabular:
  ro:
    url: jdbc:mysql://${MYSQL_HOST}:${MYSQL_PORT}/know_tabular?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true
    username: ${TABULAR_RO_USER}
    password: ${TABULAR_RO_PASSWORD}
    maximum-pool-size: 5
```

## 测试

```bash
mvn test
```

测试不依赖真实 MySQL、MinIO、Elasticsearch 或外部模型：外部边界以内存 fake 替换，Excel 解析与动态 SQL 测试在临时生成的样本与 H2 上执行。

## 版本管理约定

`.gitignore` 已排除本地配置、skill 文件、构建产物和 IDE 文件。如果某个文件曾经提交过，只写进 `.gitignore` 不会取消跟踪，需要先执行 `git rm --cached <文件>`。

代码提交由维护者手动执行；提交前请确认未包含 `application.yaml`、日志或本地密钥。
