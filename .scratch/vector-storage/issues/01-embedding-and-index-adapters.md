# 01: 嵌入与索引适配层

**Type:** task

**What to build:** 作为开发者，我希望有一段文本进来就能变成 1024 维向量、写进 `know_chunks` 再按 `document_id` 删掉的通路：嵌入客户端封装 Jina 接口（批量、串行、失败即报），索引客户端负责幂等建索引、按文档删除与批量写入，另有一条纯函数把块正文清洗成真正送去嵌入的文本。这样后续服务只调这两个接口，测试里替换成 fake 即可。

**Blocked by:** None (can start immediately)

**Status:** resolved

- [x] 嵌入客户端调用 `https://api.jina.ai/v1/embeddings`，模型 `jina-embeddings-v5-omni-small`、1024 维、`normalized=true`、`task=retrieval.passage`
- [x] API Key 从 `JINA_API_KEY` 环境变量读取；缺失时首次调用抛出带明确提示的异常，不把密钥写进仓库
- [x] 每批 10 条、串行发送；429 与 5xx 直接失败并记 warn，不做退避与重试
- [x] 清洗规则为纯函数：去掉 `![](…)` 图片引用、HTML 标签，压缩连续空行；返回空串时由调用方跳过
- [x] 索引客户端启动时幂等创建 `know_chunks`（已存在则不动），mapping 含 `chunk_id`、`document_id`、`parent_id`、`chunk_type`、`section_path`(keyword)、`ordinal`、`content`(text, ik_max_word / ik_smart)、`char_count`、`embedding`(dense_vector 1024 cosine)、`embedding_model`、`embedding_version`
- [x] 索引客户端支持按 `document_id` 删除与按分块主键为 `_id` 批量写入（每批 500）
- [x] 两个适配器均可被 fake 替换；测试不连真实 Jina、不起 ES 容器
- [x] 日志不打印正文与密钥，只记块数、批次数、异常类名

## Comments

已交付：`cn.gzhu.know.vector` 下的 `EmbeddingClient` / `JinaEmbeddingClient`、`ChunkIndex` / `ElasticsearchChunkIndex`、`ChunkVector`、`EmbeddingText`、`ElasticsearchIndexInitializer`。Jina 走 `/v1/embeddings`（`retrieval.passage`、1024 维、normalized、每批 10 条串行）；ES 走原生 REST（GET/PUT 索引、`_delete_by_query`、`_bulk`），`_id` 取分块主键，mapping 按 spec 建，`content` 用 ik_max_word / ik_smart。

偏差一处：API Key 缺失改为「首次调用时抛出 `JINA_API_KEY is not configured`」，不在启动时失败——`KnowApplicationTests` 等测试上下文没有该环境变量，启动即失败会让应用在无 key 环境完全跑不起来。

另一个取舍：没有引入 Elasticsearch Java 客户端，直接用 REST + Jackson，与 `MineruDocumentConverter` 的写法一致，也避免新增依赖与客户端版本绑定。
