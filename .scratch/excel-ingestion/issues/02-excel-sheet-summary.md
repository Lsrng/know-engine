# 02: Excel 摘要 Markdown 接入摄取链

**Type:** task

**What to build:** 作为知识库管理员，我希望 Excel 结构化完成后自动生成一份表结构摘要并走完转换、分块、向量存储，状态推进到 VECTOR_STORED，"哪张表有什么列"因此可被检索到。

**Blocked by:** 01（本目录）

**Status:** ready-for-agent

- [ ] `ConversionService` 去掉 `SKIPPED_EXTENSIONS` 的 `xls/xlsx` 跳过，改投 Excel 转换分支
- [ ] 生成 `converted/{id}/excel.md`：每张工作表一节，含物理表名、列清单表、前 5 行样例；失败工作表只写一行原因码
- [ ] 摘要写入 MinIO 后回填 `converted_object_key`，文档状态推进到 CONVERTED
- [ ] 所有工作表都失败时不写摘要、状态保持 UPLOADED，记 error 日志（含 `documentId` 与失败工作表数）
- [ ] 分块与向量存储不改代码，验收摘要块能按工作表切成一节一块并写入 `know_chunks`
- [ ] 修订把"跳过 Excel"固化成契约的测试：`ConversionFlowTest`、`ChunkingFlowTest`、`DocumentControllerTest`
- [ ] 端到端测试：两份工作表的 Excel 走完 UPLOADED → CONVERTED → CHUNKED → VECTOR_STORED，索引出现两条摘要块

## Comments

用摘要 Markdown 而不是给分块加 Excel 分支，是为了让 `ChunkingService`、状态机与现有测试契约都不动。
