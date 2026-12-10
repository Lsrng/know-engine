# know-engine

基于 Spring Boot + LangChain4j 的企业知识管理与智能问答项目。当前为调用骨架：通过百炼 OpenAI 兼容端点调用大模型，提供同步问答 API 与静态验收页面；RAG 检索能力将在此基础上逐步补充。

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
├── .scratch/chat-skeleton/spec.md     # 调用骨架的 spec
└── src/
    ├── main/
    │   ├── java/cn/gzhu/know/
    │   │   ├── KnowApplication.java
    │   │   ├── chat/                   # ChatAssistant / Controller / DTO
    │   │   └── config/                 # 全局异常处理
    │   └── resources/
    │       ├── application.yaml        # 本地配置，不提交
    │       ├── application.example.yaml
    │       └── static/index.html       # 验收页面
    └── test/
        └── java/cn/gzhu/know/
            ├── KnowApplicationTests.java
            └── chat/ChatControllerTest.java
```

## 本地运行

环境要求：JDK 17、Maven 3.x，并设置环境变量 `DASHSCOPE_API_KEY`（百炼 API Key）。

```bash
mvn spring-boot:run
```

启动后浏览器打开 `http://localhost:8080/` 使用验收页面，或直接调用 API：

```bash
curl -X POST http://localhost:8080/api/chat \
  -H 'Content-Type: application/json' \
  -d '{"question":"LangChain4j 是什么？"}'
```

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

后续接入数据库账号等敏感配置时，同样只放在本地文件（或使用环境变量），不要写入仓库。

## 版本管理约定

`.gitignore` 已排除本地配置、skill 文件、构建产物和 IDE 文件。如果某个文件曾经提交过，只写进 `.gitignore` 不会取消跟踪，需要先执行 `git rm --cached <文件>`。
