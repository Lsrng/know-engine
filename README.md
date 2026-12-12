# know-engine

基于 Spring Boot + LangChain4j 的企业知识管理与智能问答项目。当前提供同步问答 API，以及把企业资料原件纳入系统的单文件上传链路；转换、分块与向量化将在后续切片补充。

## 技术栈

| 项目 | 版本 |
| --- | --- |
| Java | 17 |
| Spring Boot | 4.2.0 |
| LangChain4j | 1.24.1（Spring Boot 4 starter `1.24.1-beta34`） |
| 构建工具 | Maven |
| groupId / artifactId | `cn.gzhu` / `know` |

## 目录结构

```text
know-engine/
├── pom.xml
├── .gitignore
├── docs/adr/                          # 架构决策记录
├── sql/schema.sql                     # 手动执行的建库建表 DDL
├── .scratch/document-upload/          # 文档上传 spec 与工单
└── src/
    ├── main/
    │   ├── java/cn/gzhu/know/
    │   │   ├── KnowApplication.java
    │   │   ├── chat/                   # ChatAssistant / Controller / DTO
    │   │   ├── config/                 # 全局异常处理
    │   │   └── document/               # 上传接口、服务、MinIO 与元数据适配
    │   └── resources/
    │       ├── application.yaml        # 本地配置，不提交
    │       ├── application.example.yaml
    │       └── static/index.html       # 问答与上传验收页面
    └── test/
        └── java/cn/gzhu/know/
            ├── KnowApplicationTests.java
            ├── chat/ChatControllerTest.java
            └── document/DocumentControllerTest.java
```

## 本地运行

环境要求：JDK 17、Maven 3.x、MySQL 8、MinIO，并设置 `DASHSCOPE_API_KEY`、`MYSQL_HOST`、`MYSQL_PORT`、`MYSQL_USER`、`MYSQL_PASSWORD`、`MINIO_ACCESS_KEY`、`MINIO_SECRET_KEY`；`MINIO_ENDPOINT` 与 `MINIO_BUCKET` 可选。

先手动执行建表脚本（应用不会自动建表）：

```bash
mysql -h "$MYSQL_HOST" -P "$MYSQL_PORT" -u "$MYSQL_USER" -p < sql/schema.sql
```

然后启动应用：

```bash
mvn spring-boot:run
```

启动后浏览器打开 `http://localhost:8080/` 使用验收页面，或直接调用 API：

```bash
curl -X POST http://localhost:8080/api/chat \
  -H 'Content-Type: application/json' \
  -d '{"question":"LangChain4j 是什么？"}'
```

上传文档（字段名固定为 `file`，单文件不超过 50MB）：

```bash
curl -F 'file=@/path/to/report.pdf;type=application/pdf' http://localhost:8080/api/documents
```

成功响应形如 `{"documentId":1,"status":"UPLOADED"}`。

打包后运行：

```bash
mvn package
java -jar target/know-0.0.1-SNAPSHOT.jar
```

## 配置说明

`src/main/resources/application.yaml` 已在 `.gitignore` 中，不会提交到仓库。首次拉取代码后请在本地自行创建，最小内容如下：

以 `src/main/resources/application.example.yaml` 为模板复制为 `application.yaml`。模型相关配置：

```yaml
langchain4j:
  open-ai:
    chat-model:
      api-key: ${DASHSCOPE_API_KEY}
      model-name: deepseek-v4.1-flash
      base-url: https://dashscope.aliyuncs.com/compatible-mode/v1
      timeout: 60s
```

数据库与 MinIO 的账号密码通过环境变量注入（`src/main/resources/application.example.yaml` 是占位模板），不要写入仓库。MinIO bucket 由应用启动时检查并幂等创建。

## 版本管理约定

`.gitignore` 已排除本地配置、skill 文件、构建产物和 IDE 文件。如果某个文件曾经提交过，只写进 `.gitignore` 不会取消跟踪，需要先执行 `git rm --cached <文件>`。
