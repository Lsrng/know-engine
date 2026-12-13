# Document Conversion Spec

Status: ready-for-agent

## Problem Statement

上传切片已经把原件存入 MinIO、元数据写入 MySQL，状态停在 UPLOADED。要让这些资料能被智能问答使用，必须把原件转换为可读 Markdown，供后续分块与向量存储使用。

需要一个职责单一的转换切片：上传成功后自动触发，按格式把原件转换成 Markdown，产物写回 MinIO、元数据回填 converted_object_key、状态推进到 CONVERTED。转换引擎先用对比实验定案，逻辑藏在统一接口后面以便将来替换。

本切片只做到 CONVERTED，不实现分块、向量化或检索；本轮处理 pdf / doc / docx / md / txt 五种格式，Excel 另有处理方案。

## Solution

提供一个异步转换流程：上传成功后投递转换任务，转换服务从 MinIO 读原件、调用选定引擎生成 Markdown、写回 MinIO 并更新元数据为 CONVERTED。用户提供第 2 个"转换按钮"不在范围内。

引擎候选为 Apache Tika 4.x 与 MinerU 在线 API，先用一次性对比实验在真实文档上比输出质量再定案；接口 `DocumentConverter` 抽象掉引擎差异。

## User Stories

1. 作为知识库管理员，我希望上传 PDF 后系统自动转换、不需要再点按钮，以便上传即可用。
2. 作为知识库管理员，我希望 DOC、DOCX 也自动转换。
3. 作为知识库管理员，我希望 MD、TXT 被视为已转换、不产生冗余产物。
4. 作为知识库管理员，我希望转换后的 Markdown 留在 MinIO 且元数据有对象键，以便后续分块阶段能取到。
5. 作为知识库管理员，我希望转换成功后状态变为 CONVERTED，以便一眼看出进度。
6. 作为运维人员，我希望 xls/xlsx 上传仍被接受但不进入本轮转换，状态保持 UPLOADED，以便等 Excel 专项方案接手。
7. 作为开发者，我希望转换引擎藏在接口后面，以便对比实验后替换赢家。
8. 作为开发者，我希望术语统一用「转换」而非「解析」，以便阶段名称准确。
9. 作为开发者，我希望对比实验用真实文档跑出 Markdown 样本再定引擎，以便不靠文档宣传做决定。
10. 作为运维人员，我希望 MinerU 在线 API 的使用记录在架构决策中，以便数据出网的合规风险可追溯。
11. 作为开发者，我希望转换失败的文档保持 UPLOADED 并记录日志，以便不引入新状态就能定位问题。
12. 作为后续切片开发者，我希望本轮不实现分块与向量化，以便本切片边界清晰。

## Implementation Decisions

- **术语**：交付物中只用「转换」，不用「解析」；口语可随意。
- **模块边界**：新增转换功能模块（服务 + 引擎接口 + 至少一个实现 + 上传后投递任务的衔接），不新建分块、向量化、检索模块。不改动上传接口契约与白名单。
- **范围**：本轮只处理 pdf / doc / docx / md / txt；xls/xlsx 上传照旧接受但转换器跳过，状态保持 UPLOADED，留给 Excel 专项。
- **触发**：上传成功后投递异步转换任务，转换在上传请求之外执行。不提供用户侧第二个转换按钮。
  - _修订 ADR-0002「不在上传请求内触发」——见 ADR-0003；该 ADR 的内核（原件长期留存、转换可独立重跑）仍然保留。_
- **状态推进**：本轮状态仍为五态 `INIT → UPLOADED → CONVERTED → CHUNKED → VECTOR_STORED`，**不加** `CONVERTING`、`FAILED`。转换成功 UPLOADED → CONVERTED；转换失败保持 UPLOADED 并记录日志。
- **产物对象键**：`converted/{id}/{原文件名}.md`，与原件 `documents/{id}/{文件名}` 平行；重跑覆盖同一键。MD/TXT 不生成新对象，converted_object_key 指向原件对象键，直接置 CONVERTED。
- **图片资产**：Markdown 正文只写相对引用，引擎返回的图片与正文一起落库到 `converted/{id}/images/{name}`，先写图片再写正文，见 ADR-0006。读取通道（预览接口、预签名 URL）不在本切片。
- **引擎选型**：一次性对比实验已定案，选 MinerU 在线 API 的精准解析接口（`/api/v4`，`model_version=pipeline`），见 ADR-0004。候选 Apache Tika 4.x 与 MinerU 在线 API 均用官方公开样本跑通，再在用户提供的 342 页产品手册上确认；同一份分别跑两引擎，固定对比维度：标题/列表层级、表格网格与跨页、阅读顺序、公式、扫描件 OCR、耗时、消耗页数。MinerU 保留标题、表格网格、图片锚点与公式，Tika 输出近似平铺文本，故落选；MinerU vlm 模型在公开样本上失败，同样落选。实验代码是一次性 throwaway，放在 `target/bakeoff/`，不进主代码。扫描件 OCR 无样本，未在实验中验证。后续补充 `conversion.engine=tika|mineru` 开关，默认 `mineru`，Tika 仅作本地验证引擎，见 ADR-0005。
- **MinerU 出网**：允许把文档送到 mineru.net 在线 API；调用 API 不触发"必须标注使用 MinerU"的许可义务（该义务针对自托管后向第三方提供服务）；上线前需向官方书面确认数据留存与不训练条款。
- **失败与重试**：本轮不做重试。不引入 `FAILED`、不做定时扫描、不做 MQ 死信、不做管理端重试入口。失败保持 UPLOADED + 日志。待基本流程跑完后再考虑加入（见 Deferred Work）。
- **数据访问**：转换产物与原件一样只存对象键，访问地址在使用时由 endpoint、bucket、对象键拼出。
- **日志**：不打印密钥、请求体或文件内容。

## Testing Decisions

- 测试只断言外部可观察行为：转换后对象是否存在、元数据字段是否正确、状态是否正确，不测试内部方法调用。
- 引擎在测试边界替换为 fake，不依赖真实 MinIO、真实 API key 或真实模型。
- 覆盖：五种格式各自转换成功、MD/TXT 指针复用、上传后自动触发、失败保持 UPLOADED、Markdown 引用的图片资产可取到。
- 对比实验本身不是自动化测试，是一次性人工评估，结论落到 ADR。

## Deferred Work（基本流程跑完后再考虑）

- 引入 `CONVERTING` / `FAILED` 状态，区分"进行中"、"暂时失败"、"永久失败"，并重写本 spec 与上传切片 spec 中关于"不设 FAILED"的约定，以新 ADR 记录这次扩展。
- 失败重试：定时扫描 UPLOADED/FAILED 且 attempts < N 重投，或引入 MQ 死信，或提供管理侧重试入口（非用户侧转换按钮）。
- Excel（xls/xlsx）转换的专项方案。
- 分块、向量化、检索接通。

## Out of Scope

- 第二个用户侧"转换"按钮。
- 状态查询接口、文档列表。
- 批量转换的部分成功语义。
- 鉴权、用户隔离。
- 数据库迁移工具、自动建表。

## Further Notes

- 术语与状态机见 GLOSSARY.md；上传与转换解耦见 ADR-0002；上传后自动触发的修订由工单 01 交付，引擎选型 ADR 由工单 02 交付。
- 本轮"完成"定义为：五种格式上传后自动转换、产物在 MinIO、元数据回填、状态 CONVERTED；xls/xlsx 保持 UPLOADED；对比实验结论落 ADR。
- 工单分解：01 触发修订 ADR、02 引擎对比实验与选型 ADR、03 TXT/MD 直通主链路（阻塞于 01）、04 PDF/DOC/DOCX 接入（阻塞于 02 与 03）、05 可配置的转换引擎开关（默认 MinerU）、06 转换产物带上 Markdown 引用的图片（阻塞于 04 与 05）。01/02 为文档型工单，03/04/05/06 为代码切片。
