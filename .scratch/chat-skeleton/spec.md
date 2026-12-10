# Chat Skeleton Spec

Status: ready-for-agent

## 需求

在现有 Spring Boot 4.2.0 / Java 17 空骨架上，实现“调用大模型 API 并输出结果”的最基础链路，作为后续 RAG 企业知识管理与智能问答系统的调用骨架。

本轮范围：

- 同步 `POST /api/chat`：请求 `{"question":"..."}`，响应 `{"answer":"..."}`。
- 模型：阿里云百炼 `deepseek-v4.1-flash`，密钥来自环境变量 `${DASHSCOPE_API_KEY}`。
- 静态验收页面：浏览器打开根路径，输入问题并提交，展示回答或错误。
- 目录：只建本轮有真实代码的 `cn.gzhu.know.chat` 与 `cn.gzhu.know.config` 包；RAG 的 ingestion / retrieval / store 规划留待后续切片，不建空占位包。

本轮不做：

- RAG 检索、文档摄取、向量库、会话记忆、历史记录。
- 流式输出（SSE）、Markdown 渲染、前端构建工具链。

## 方案

### 依赖与集成方式

- `dev.langchain4j:langchain4j-open-ai-spring-boot4-starter:1.24.1-beta34`
- `dev.langchain4j:langchain4j-spring-boot4-starter:1.24.1-beta34`
- `org.springframework.boot:spring-boot-starter-validation`
- 使用声明式 AI Services：`@AiService` 接口 `ChatAssistant.chat(String)`，方法上用 `@SystemMessage` 预留 system prompt 位置；Controller 注入该接口，不直接依赖 `ChatModel`。
- 调用百炼的 OpenAI 兼容端点，而非 DashScope 原生模块（原生模块文档未列 DeepSeek 模型）。

### 配置

本地 `src/main/resources/application.yaml`（已 gitignore）：

```yaml
langchain4j:
  open-ai:
    chat-model:
      api-key: ${DASHSCOPE_API_KEY}
      model-name: deepseek-v4.1-flash
      base-url: https://dashscope.aliyuncs.com/compatible-mode/v1
      timeout: 60s
```

仓库内提交脱敏模板 `src/main/resources/application.example.yaml`。新域名写法在模板注释中给出。密钥只通过环境变量注入，日志不打印密钥。

### 代码结构

```text
cn.gzhu.know
├── KnowApplication.java
├── chat
│   ├── ChatRequest.java      # record: question（@NotBlank）
│   ├── ChatResponse.java     # record: answer
│   ├── ChatAssistant.java    # @AiService，@SystemMessage
│   └── ChatController.java   # POST /api/chat
└── config
    └── GlobalExceptionHandler.java  # 仅作用于 ChatController
```

### 错误处理

- `question` 为空或空白 → 400，返回 `{"error":"..."}`。
- 模型调用异常 → 502，返回 `{"error":"模型调用失败，请稍后重试"}`。
- 日志只记录异常类名，不输出可能包含密钥的请求细节。

### 测试与验收

- 自动化：`@WebMvcTest(ChatController.class)` + `@MockitoBean ChatAssistant`，验证正常响应、空参数 400、模型异常 502。不依赖真实 API key。
- 人工验收：设置 `DASHSCOPE_API_KEY` 后启动应用，浏览器打开 `http://localhost:8080/`，输入问题并看到回答。
- 可选直连验证：

```bash
curl -sS -X POST http://localhost:8080/api/chat \
  -H 'Content-Type: application/json' \
  -d '{"question":"LangChain4j 是什么？"}'
```

## 决策记录

- `docs/adr/0001-use-openai-compatible-endpoint-on-boot4.md`

GLOSSARY 本轮不创建：骨架尚无落地的领域术语；“企业知识/知识库”等留到 RAG 切片中精确定义后再收录。
