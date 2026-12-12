# 04: PDF/DOC/DOCX 转换接入选定引擎

**Type:** task

**What to build:** 作为知识库管理员，我上传 PDF、DOC、DOCX 后系统自动把它们转换为 Markdown、产物写入对象存储、元数据回填对象键、状态变为 CONVERTED，以便后续分块阶段能取到可读内容；作为开发者，我用 02 定案的引擎实现转换接口，并让失败文档保持 UPLOADED 且可定位。本票包含走 HTTP 边界的自动化测试，引擎在测试边界替换为 fake。

**Blocked by:** 02, 03

**Status:** resolved

- [x] PDF、DOC、DOCX 上传成功后自动触发转换，不需要第二个按钮
- [x] 用 02 定案的引擎实现转换接口，把三种格式转为可读 Markdown
- [x] 转换产物写入 `converted/{id}/{原文件名}.md`，与原件路径平行；重跑覆盖同一对象键
- [x] 元数据回填 `converted_object_key`，状态从 UPLOADED 推进到 CONVERTED
- [x] 转换失败时状态保持 UPLOADED 并记录日志，不引入新状态、不做重试
- [x] 日志不打印密钥、请求体或文件内容
- [x] 若引擎为 MinerU 在线 API：任务提交与状态轮询封装在实现内部，不暴露到上传接口；密钥走配置不入库不入仓
- [x] HTTP 边界的自动化测试覆盖三种格式各自转换成功、产物与元数据正确、失败保持 UPLOADED；不依赖真实 API key 或真实引擎
- [x] 不实现分块、向量化、检索、状态查询接口或文档列表

## Comments

已交付 `MineruDocumentConverter`：按 ADR-0004 的 pipeline 模型提交 `/api/v4/file-urls/batch`、PUT 原件、轮询批量结果、下载 zip 取 `full.md`；PDF 实测单次 200 页上限，超过时按 `page_ranges` 分段提交后合并。token 通过 `MINERU_API_TOKEN` 注入配置，不写入仓库；日志只记异常类名。HTTP 边界测试用 fake 引擎覆盖 PDF/DOC/DOCX 成功与失败保持 UPLOADED。另用公开样本对 Java 转换器做了一次端到端验证（51,684 字符），脚本在 `target/bakeoff/` 临时目录。
