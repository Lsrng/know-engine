# 向量存储用 Jina 嵌入与 Elasticsearch 索引

分块的叶子块用 Jina `jina-embeddings-v5-omni-small`（1024 维、L2 归一化、`task=retrieval.passage`）生成向量，写入已在同一台服务器上单节点部署的 Elasticsearch 9.4.10 索引 `know_chunks`（`dense_vector` 1024 维、cosine）；MySQL 的 `document_chunk` 仍是真相源，索引可随时重建。

选 ES 是因为它已经在这套栈里跑着（单节点 + analysis-ik 9.4.10），`content` 字段用 `ik_max_word` 建索引就顺带把将来混合检索（BM25 + kNN）的路铺好，不需要再养一个新组件。选 Jina 这个模型是因为它在同一向量空间里同时支持文本与图片，给后续"图片块"留了上升空间；对比过的阿里云兼容端点不支持 `text_type`，也不支持图片输入。

Considered Options: DashScope `text-embedding-v4` + 自研 MySQL 向量列与暴力余弦——零新组件，但离"能承受增长的检索"太远，否决；Milvus——还要再养 etcd 与对象存储，这个规模撑不起，否决；Qdrant——单容器且 LangChain4j 有官方集成，但同机已有一台 ES，而 ES 还兼顾中文分词与混合检索，否决。

Consequences: **摄取**链路第一次把文档正文发到第三方服务（api.jina.ai），上线前需确认企业数据出网许可；免费档 500 RPM / 100 万 TPM，一本 342 页手册约几十万 token，重跑全量要留意额度；换嵌入模型必须全量重嵌，索引里存了 `embedding_model` 与 `embedding_version` 便于精确定位待重嵌文档；索引与 MySQL 之间不做分布式事务，只能靠"先删后写、失败保持 CHUNKED"保证最终一致。
