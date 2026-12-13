# 01: 分块主链路打穿到 CHUNKED

**Type:** task

**What to build:** 作为知识库管理员，我上传并转换完成的文档会自动被切成块，块表里能按顺序看到每块的正文与标题路径，状态变成 CHUNKED，不需要额外操作；作为开发者，我在这条最窄路径上建立分块表、仓储、切分器接口、分块服务与投递骨架，后续的切分细节只需要替换切分器内部。

**Blocked by:** None (can start immediately)

**Status:** resolved

- [x] `document_chunk` 表按 spec 约定建好（含 `chunk_level`、`parent_id`、`ordinal`、`section_path`、`char_count`、`content_hash`），`schema.sql` 与实体一致
- [x] 转换成功推进到 CONVERTED 之后自动投递分块任务，用户无需任何额外操作
- [x] 分块服务从 MinIO 读 `converted_object_key` 指向的 Markdown；MD/TXT 直通文档读原件对象键
- [x] 按 Markdown 标题切出 section，记录标题链与文档内连续序号
- [x] 无标题文档整篇作为一个块，不报错
- [x] 删除旧块、插入新块、状态推进在同一事务内完成；失败整体回滚，状态保持 CONVERTED 且不残留半套块
- [x] 失败记 error 日志，只含 `documentId` 与异常类名，不打印正文
- [x] 服务边界测试：fake 对象存储 + 测试库，覆盖自动投递、状态推进到 CHUNKED、重跑替换旧块、失败保持 CONVERTED
- [x] 不改动上传与转换的接口契约，不引入 `CHUNKING` / `FAILED` 状态

## Comments

已交付：`cn.gzhu.know.chunk` 下的 `ChunkLevel`、`ChunkType`、`ChunkDraft`、`DocumentChunk`、`DocumentChunkMapper`、`ChunkSplitter` / `MarkdownChunkSplitter`、`ChunkStore` / `MyBatisChunkStore`、`ChunkingService`、`ChunkingTaskDispatcher` / `AsyncChunkingTaskDispatcher`、`ChunkingTrigger`。`ConversionService` 在推进 CONVERTED 后发布 `DocumentConvertedEvent`，分块阶段用 `@EventListener` 接力并异步投递，转换切片自身的测试无需改动。`MyBatisChunkStore.replaceAndMarkChunked` 在一个事务里删旧块、插新块并 `UPDATE status=CHUNKED`。`ChunkingFlowTest` 在 HTTP 边界覆盖自动投递、状态推进、重跑替换与失败保持 CONVERTED。

说明：分块服务只处理 `status=CONVERTED` 的文档，重跑需要先把状态回退到 CONVERTED；与转换切片一致，不提供用户侧重跑入口。
