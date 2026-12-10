# 使用 Spring Boot 4 starter 与 OpenAI 兼容端点调用百炼 DeepSeek

项目运行在 Spring Boot 4.2.0 / Java 17。调用百炼 `deepseek-v4.1-flash` 时，选择 LangChain4j 的 `-spring-boot4-starter` 系列依赖，并通过 OpenAI 兼容端点（`https://dashscope.aliyuncs.com/compatible-mode/v1`）发起请求，而不使用 DashScope 原生模块。

Spring Boot 3 的 `-spring-boot-starter` 依赖与 Boot 4 不兼容（RestClient 自动配置包路径变化），且社区 DashScope 模块的文档未列出 DeepSeek 模型；OpenAI 兼容端点是百炼支持 DeepSeek 的通用入口，能直接复用 LangChain4j 的 `langchain4j-open-ai-spring-boot4-starter` 与声明式 AI Services。

代价是兼容端点的能力受 OpenAI 协议子集约束，百炼专有能力（如 WorkspaceId 新域名下的多工作空间路由）需要在后续需要时通过配置切换，而不是换用另一套 SDK。
