# 01: 单文件上传打通上传主链路

**What to build:** 作为知识库管理员，我可以在验收页面选择一个 PDF 并上传，系统校验通过后把原件存入对象存储、把元数据写进数据库，页面显示返回的数字 documentId 和 UPLOADED 状态；同样的行为也能用 curl 复现。本票包含供手动执行的建表 DDL、启动时检查并创建 bucket、上传接口、页面上传区，以及走 HTTP 边界的自动化测试。

**Blocked by:** None (can start immediately).

**Status:** ready-for-human

- [x] 交付的 DDL 文件可被手动执行：自动创建 `know` 库（utf8mb4 / utf8mb4_0900_ai_ci）并切换到该库，建出的表包含 spec 中约定的全部字段
- [x] 元数据持久化采用 MyBatis-Plus，主键走数据库自增而非雪花算法
- [x] 应用启动时若 bucket 不存在则自动创建
- [x] 页面上传一个 PDF 后返回 200，响应体为 `{"documentId": <数字>, "status": "UPLOADED"}`
- [x] 对象存储中出现 `documents/{id}/{清洗后的文件名}` 对象，内容与上传文件一致
- [x] 数据库记录包含正确的原始文件名、对象键、MIME、扩展名、字节数、创建与更新时间，状态为 UPLOADED
- [x] 上传用户 ID 与转换产物对象键两列在上传后为 NULL
- [x] 重复上传同一文件得到不同的 documentId，且先前对象不被覆盖
- [ ] `curl -F file=@...` 上传走通同一条链路
- [x] HTTP 边界的自动化测试覆盖成功路径，不依赖真实对象存储或外部服务

## Comments

- 2026-12-12：上传接口、MinIO 适配、MyBatis-Plus 元数据持久化、启动建 bucket、静态页面上传区与手动执行 DDL 均已交付。`mvn test` 通过（22 个测试，0 失败 / 0 错误）。DDL 额外包含 `document_id_seq`：对象键含 documentId，需在写 MinIO 前由数据库自增分配 id，避免雪花算法。页面上传与 `curl -F` 的端到端验收仍需在有 MySQL / MinIO 的环境人工执行。
- 2026-12-12：用户已在前端页面实测上传 PDF 成功，页面项验收通过；`curl -F` 仍待人工执行。
