# 02: 向量存储链路推进到 VECTOR_STORED

**Type:** task

**What to build:** 作为知识库管理员，我希望分块完成的文档自动被向量化：服务只取叶子块、构造带标题路径的嵌入文本、按文档先删旧向量再批量写入索引，全部成功后状态变成 VECTOR_STORED；中途任一批失败时状态停在 CHUNKED、日志能定位到哪一批，重跑可以从头再来而不会留下重复向量。

**Blocked by:** 01（本目录）、03（`.scratch/document-chunking/issues/03-atomic-blocks.md`）

**Status:** resolved

- [x] 分块推进到 CHUNKED 之后自动投递向量存储任务，用户无需任何额外操作
- [x] 只取 `chunk_level = LEAF` 的块，父块不进索引
- [x] 嵌入文本为 `section_path` + 换行 + 清洗正文；清洗后为空的块跳过并记 info 计数
- [x] 写入顺序：按 `document_id` 删除旧向量 → 每批 500 条批量写入 → 更新状态为 VECTOR_STORED
- [x] 索引文档 `_id` 等于分块主键，重复写入幂等
- [x] 任一批失败时状态保持 CHUNKED，error 日志含 `documentId` 与失败批次数，不打印正文
- [x] 索引文档带上 `embedding_model` 与 `embedding_version`
- [x] 测试：fake 嵌入 + fake 索引，断言只嵌叶子、删除先于写入、状态推进、失败保持 CHUNKED
- [x] 不实现检索、问答接入、混合检索与图片嵌入

## Comments

已交付：`VectorStorageService`、`AsyncVectorStorageTaskDispatcher`、`VectorStorageTrigger`，以及分块侧的 `DocumentChunkedEvent`。分块事务提交后发布事件触发本阶段；服务只取 `LEAF`，按 `section_path + 清洗正文` 分批嵌入（10 条/批），先 `_delete_by_query` 再 `_bulk`（500 条/批），成功后推进 VECTOR_STORED；任一步失败保持 CHUNKED，error 日志记 `documentId`、失败批次数与异常类名。

取舍：嵌入在删除之前全部算完——先拿到所有向量再动索引，避免「旧向量已删、嵌入却失败」把文档留在空索引状态。`VectorStorageFlowTest` 在 HTTP 边界覆盖整链、只嵌叶子与失败路径。
