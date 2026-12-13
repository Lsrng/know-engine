# Vector Storage Spec

Status: ready-for-agent

## Problem Statement

分块把转换产物切成了可定位的块，状态停在 CHUNKED，但块表里只有正文，没有向量。问答要按语义找相关段落，就必须先把叶子块交给嵌入模型、把结果写进向量索引——现在这两件事都不存在：没有嵌入模型调用，也没有任何向量数据。

## Solution

新增**向量存储**阶段：分块完成后自动投递任务；服务读取该文档的全部叶子块，按固定规则构造嵌入文本（标题路径 + 清洗后的正文），调用 Jina 嵌入接口得到 1024 维向量，按 `document_id` 先删除旧向量、再批量写入 Elasticsearch 索引 `know_chunks`，全部成功后把**文档状态**从 CHUNKED 推进到 VECTOR_STORED。

真相源仍是 MySQL 的分块表，索引是派生副本，可随时重建。本切片不接检索与问答。

## User Stories

1. 作为知识库管理员，我希望分块完成后自动向量化，不需要再点按钮。
2. 作为知识库管理员，我希望状态变成 VECTOR_STORED 时才代表这份资料真的可以被问答找到。
3. 作为知识库管理员，我希望重新向量化时旧向量被清掉，不要检索出重复段落。
4. 作为知识库管理员，我希望换了嵌入模型之后，能查出哪些文档是用旧模型嵌的，以便安排重嵌。
5. 作为开发者，我希望只有叶子块进索引，父块不参与检索，避免父子同时命中。
6. 作为开发者，我希望嵌入文本带上标题路径，让脱离章节的叶子块仍保留上下文。
7. 作为开发者，我希望嵌入前剥掉图片引用与 HTML 标签，避免这些噪声拉偏向量。
8. 作为开发者，我希望存进库的正文与送去嵌入的文本分开：库里的正文保持原样，嵌入按规则现算。
9. 作为开发者，我希望索引文档 `_id` 就是分块主键，重复写入天然幂等。
10. 作为开发者，我希望按 `document_id` 整批删除，重切后不留孤儿向量。
11. 作为运维人员，我希望嵌入失败时状态停在 CHUNKED，日志能定位到哪个文档的哪一批失败。
12. 作为运维人员，我希望批量小、串行发送，不要因为撞上免费额度限流把整篇打挂。
13. 作为检索切片开发者，我希望索引里的正文已经用中文分词器建好索引，将来接混合检索不用改 mapping。
14. 作为后续切片开发者，我希望本轮不写检索与问答接入，以便本切片边界清晰。

## Implementation Decisions

- **模块边界**：新增向量存储模块（嵌入客户端 + 索引客户端 + 向量存储服务），不改动上传、转换、分块的接口契约，只在分块推进到 CHUNKED 之后多一次投递。
- **触发**：分块成功后投递向量存储任务，异步执行；不提供用户侧按钮。
- **状态推进**：CHUNKED → VECTOR_STORED；失败保持 CHUNKED 并记 error 日志，不引入新状态。
- **索引范围**：只取 `chunk_level = LEAF` 的块，父块永远不进索引（见 ADR-0007）。
- **嵌入文本规则**：`section_path` + 换行 + 清洗后的正文；清洗指去掉 `![](…)` 图片引用、去掉 HTML 标签、压缩连续空行。清洗后为空的块（纯图片块）跳过不嵌，记 info 计数。规则带版本号常量，与模型名一起写入索引文档。
- **嵌入模型**：`jina-embeddings-v5-omni-small`，1024 维，`normalized=true`，`task=retrieval.passage`；API Key 从 `JINA_API_KEY` 环境变量读取，不落仓库。
- **批量与限流**：每批 10 条、串行发送；遇到 429 或 5xx 直接失败并记 warn，不做退避与重试——批量小到不会持续撞限流。
- **索引结构**：索引名 `know_chunks`，`_id` 取分块主键，字段为 `chunk_id`、`document_id`、`parent_id`、`chunk_type`、`section_path`（keyword）、`ordinal`、`content`（text，`ik_max_word` 建索引 / `ik_smart` 搜索）、`char_count`、`embedding`（`dense_vector`，1024 维，cosine）、`embedding_model`、`embedding_version`。
- **写入顺序**：按 `document_id` 删除旧文档 → 批量写入（每批 500）→ 更新状态为 VECTOR_STORED。索引与 MySQL 之间不做分布式事务，靠"先删后写 + 失败保持 CHUNKED"保证最终一致。
- **索引自举**：启动时检查索引是否存在，不存在则按 mapping 创建；已存在则不动，不自动改 mapping。
- **连接配置**：ES 走现有单节点部署（http 直连、无 TLS），地址与账号走配置项与环境变量。
- **适配层**：自建嵌入客户端与索引客户端两个接口，不引入 LangChain4j 的 `EmbeddingStore`——它把业务元数据塞进单个字段，按文档删除与按层级过滤都要绕 filter 表达式，不如直接用 ES 客户端。
- **日志**：只记 `documentId`、块数、批次数、异常类名；不打印正文与密钥。

## Testing Decisions

- 嵌入客户端与索引客户端在测试边界替换为 fake：fake 嵌入返回确定性的 1024 维向量，fake 索引记录调用序列。不调用 Jina、不启动 ES 容器、不烧 token。
- 服务层测试在服务边界调用，断言外部可观察行为：只嵌叶子块、删除先于写入、状态推进到 VECTOR_STORED、任一批失败时状态保持 CHUNKED、嵌入文本含标题路径且不含图片引用。
- 清洗规则与嵌入文本构造用纯函数单测覆盖（图片引用、HTML 标签、连续空行、纯图片块）。
- 人工验收：拿一本已分块的手册跑完整链路，在 ES 控制台手工做一次 kNN 查询确认能按语义召回；这条不写成自动化测试，结论记入工单 Comments。

## Out of Scope

- 检索、问答接入、`ContentRetriever`。
- 混合检索（BM25 + kNN）与 rerank。
- 按 `content_hash` 跳过未变化块的重嵌。
- 图片块与图片嵌入。
- 索引别名、蓝绿切换、重建脚本。
- 鉴权与用户隔离、数据库迁移工具。

## Deferred Work

- 检索切片：查询侧嵌入用 `task=retrieval.query`，命中叶子按 `parent_id` 回取父块组上下文。
- 混合检索与 rerank。
- 增量重嵌：用 `content_hash` + `embedding_model` 定位需要重做的块。
- 图片块嵌入：模型支持图片输入，等文本召回基线稳定后再加。

## Further Notes

- 前置切片：`.scratch/document-chunking/spec.md`，本切片 02 票阻塞于其 03 票。
- 选型理由与出网风险见 `docs/adr/0008-jina-embeddings-and-elasticsearch-for-vector-storage.md`。
- 本轮"完成"定义为：分块完成的文档自动嵌入、索引里只有叶子块、状态 VECTOR_STORED；失败保持 CHUNKED。
- 工单分解：01 嵌入与索引适配层（含嵌入文本清洗规则），02 向量存储链路与状态推进。02 阻塞于 01 与分块切片 03。
