# Excel Ingestion Spec

Status: ready-for-agent

## Problem Statement

`xls/xlsx` 现在能上传，但**转换**阶段被直接跳过（`ConversionService` 的 `SKIPPED_EXTENSIONS`），**文档状态**永远停在 UPLOADED：问答查不到它，人也只能回原件里翻。而 Excel 的价值主要在可计算的明细——筛选、聚合、排序、比较——把它当成散文塞进向量库，模型没有手段求和，也没有手段核对。

本切片只处理**规整表**：假定提交的 Excel 都是"一行表头 + 记录行"。把每张**工作表**复制成 MySQL 物理表加列元数据，供受控 Text-to-SQL 查询；同时产出一份**表结构摘要** Markdown 走现有**分块**与**向量存储**，让"哪张表有什么列"能被检索到。非规整表（多级表头、合并单元格、小计行、版式报表）本轮不处理，见 Deferred Work。

## Solution

上传后照旧触发**转换**；Excel 的转换分支逐张工作表读取，判定表头与列类型，建物理表并批量写入，同时生成摘要 Markdown 写回 MinIO、回填 `converted_object_key` 并推进到 CONVERTED，后续**分块**与**向量存储**原样复用，**文档状态**机不动。

查询侧新增一个独立的表格问答接口：按字面重叠挑候选表、模型生成单条 SELECT、AST 校验后交给只读数据源执行，结果以表格加一句说明返回。该接口与现有 `/api/chat` 分开，等检索切片落地后再决定合并。

## User Stories

1. 作为知识库管理员，我希望上传 Excel 后自动变成可查询的数据，不需要手工导库。
2. 作为知识库管理员，我希望多张工作表各自成为一张可查询的表，而不是被合并成一张。
3. 作为知识库管理员，我希望表列出了差错时能看到原因（哪一行当表头、为什么判失败），而不是只看到"失败"。
4. 作为知识库管理员，我希望重跑同一份 Excel 不会留下重复表或重复数据。
5. 作为业务同事，我希望问"华东区 2024 年 Q3 销售额多少"时系统真的去算，而不是给我一段相关文字。
6. 作为业务同事，我希望结果告诉我用的是哪张表、哪条 SQL，以便我自己复核。
7. 作为业务同事，我希望结果超过 200 行时被明确告知只展示了前 200 行。
8. 作为业务同事，我希望问不到数据时得到"未查询到匹配数据"，而不是一个编出来的数字。
9. 作为开发者，我希望只有结构化的表参与 SQL 生成，摘要块不参与，避免同一份数据两条路径同时命中。
10. 作为开发者，我希望原值是文本原文（"12.5%"、"1,234"），而不是被我推断的类型改写。
11. 作为开发者，我希望数字落库前清掉 `4.60000000000000` 这种精度尾巴。
12. 作为业务同事，我希望单位判不准的表被直接拒收，而不是给我一个差 100 倍的答案。
13. 作为开发者，我希望模型能看到的表名与列名是我生成的 `c1..cN`，用户数据不进入标识符。
14. 作为运维人员，我希望查询走独立只读账号，最坏情况也只可能读坏一张表，不可能写库。
15. 作为运维人员，我希望工作表被判失败时有 info 或 warn 日志与原因码，不必翻原件就能定位。
16. 作为后续切片开发者，我希望非规整表与查询降级留了明确的接口位置，而不是塞进本切片。

## Implementation Decisions

- **范围**：只处理规整表。兜底分两层——工作表级：定不出表头、列类型不一致、格式不可判定、超阈值、空表的工作表记 `FAILED` 并留证据（原因码 `HEADER_NOT_FOUND` / `COLUMN_TYPE_INCONSISTENT` / `FORMAT_UNKNOWN` / `TOO_MANY_ROWS` / `TOO_MANY_COLUMNS` / `EMPTY_SHEET` / `INSTALL_FAILED`），其余工作表继续；文档级：只有当**所有**工作表都失败时，文档保持 UPLOADED 并记 error。
- **解析库**：Apache Fesod `org.apache.fesod:fesod-sheet:2.0.1`，流式逐行读，内存 O(行)；不直接用 POI API，POI 只作为传递依赖存在。写入方向不用 Fesod 的写能力，落库走 MyBatis-Plus 动态 SQL。
- **两遍读**：第一遍只读前 100 行判定表头与列类型，判定失败即停、不建表；第二遍从头流式写入。不在内存里缓存整表。
- **表头判定**（确定性规则，不调模型）：候选表头行 = 前 10 行里第一个"非空单元格 ≥ 2"的行；要求该行非空列覆盖其下数据列 ≥ 80%；要求其下前 50 行采样中每列"同类型占比" ≥ 95%；表头单元格不得全部能解析成数字或日期。不满足则原因码 `HEADER_NOT_FOUND` 或 `COLUMN_TYPE_INCONSISTENT`。
- **列命名**：物理列按工作表列序取 `c1..cN`，表头为空时仍占位并在元数据里留空原名；重名列在元数据里追加 `_2`、`_3`，物理列不受影响。中文原名、`inferred_type`（NUMBER / DATE / TEXT）、单位（从列名括号内提取，如"销售额（万元）"）、格式串与 `format_available` 都进元数据。
- **值落库**：所有列 `TEXT`，存**显示文本**——格式可用时按 `dataFormatData` 渲染（百分比、千分位、日期），格式读不到时存 `numberValue` 原值；`numberValue` 一律走 `stripTrailingZeros().toPlainString()`，`stripTrailingZeros` 会把整数 `100` 变成 `1E+2`，不能再漏掉 `toPlainString`；空单元格存 NULL。不按推断类型建 `DECIMAL` / `DATE` 列，避免类型误判把数据写坏且不可逆。
- **格式可用性必须落库**：每个列元数据都记 `format_available`，这是后续所有兜底的唯一依据；没有它就无法区分"这列本来就是 0.125"和"这列是 12.5% 但格式丢了"。
- **格式缺失的处置**（`FORMAT_UNKNOWN`）：当某列的 `format_available=false`，且（列名命中 `率|比|占比|百分比|折扣|涨幅`，或该列整列都是 20000–60000 之间的整数、疑似日期序列号）时，整张工作表判 `FAILED` 并留证据，不落库。单位不可判定的数值列一旦进表，`SUM` 会静默偏差 100 倍或日期范围筛选恒为空，错得看不出来，比拒收危险得多。
- **格式缺失的度量**：每份文件记一条汇总日志（不含单元格内容）：`format_available=false` 的列数与占比，用来先量清手上文件的命中率，再决定要不要扩展判定规则。
- **物理表**：建在独立库 `know_tabular` 下，`CREATE TABLE x{documentId}s{sheetIndex} (row_no INT NOT NULL, c1 TEXT, ..., PRIMARY KEY (row_no))`；`row_no` 是原工作表行号，保留回原件的能力。重跑先 `DROP TABLE IF EXISTS`。表名与列名全部由服务生成，不接收用户或模型输入。
- **元数据表**：`excel_sheet`（`document_id`、`sheet_index`、`sheet_name`、`table_name`、`status` READY / FAILED、`row_count`、`column_count`、`header_row_no`、`evidence`、`created_at`）与 `excel_column`（`sheet_id`、`column_key`、`column_index`、`original_name`、`inferred_type`、`unit`、`format_string`、`format_available`、`sample_values`、`created_at`），DDL 追加到 `sql/schema.sql`，仍由人工执行。
- **写入顺序**：先 DDL 后数据——DDL 有隐式提交，无法和数据放进一个事务，因此"建表 → 分批写入（500 行/批）→ 全部成功才置 `READY`"；中途失败 `DROP TABLE` 并置 `FAILED`（`INSTALL_FAILED`）。
- **摘要 Markdown**：`converted/{id}/excel.md`，每张工作表一节（`## 工作表：{name}`），内容为物理表名、列清单表（列键 / 原名 / 类型 / 单位 / 格式）、前 5 行样例；失败的工作表只写一行"该工作表未能结构化：{原因码}"。写完回填 `converted_object_key`、置 CONVERTED，**分块**与**向量存储**不改代码。
- **状态机**：不加新状态。"表已就绪"由 `excel_sheet.status` 表达，**文档状态**继续表达"能不能被问答找到"。
- **阈值**：单工作表 ≤ 5 万行、≤ 40 列，超限直接 `FAILED`（`TOO_MANY_ROWS` / `TOO_MANY_COLUMNS`），不降级走向量路径。配置项 `excel.max-rows`、`excel.max-columns`。
- **查询接口**：`POST /api/tabular/query`，请求 `{"question"}`，响应 `{answer, sql, columns, rows, rowCount, truncated, tables}`。与 `/api/chat` 分离，现有问答契约不动。
- **选表**：候选 = `excel_sheet.status='READY'` 且表名或列原名与问题有字面重叠的表；候选超过 5 张按重叠度截断；无候选直接回答"未找到可回答该问题的表格"。
- **生成与校验**：prompt 给每张候选表的等价 `CREATE TABLE` 描述（列键 + 原名 + 类型 + 单位）加 3 行样例（截断 40 字符、剔换行与反引号）；模型只输出一条 SELECT；用 JSqlParser 做 AST 校验——必须单条 Select、所有表名命中白名单、禁止系统库与 `INTO OUTFILE`、禁止多语句。
- **执行**：独立只读数据源 `tabular.ro.*`，指向独立库 `know_tabular`，只读账号在该库仅有 `SELECT`；实现用 `JdbcTemplate`。外层包一层 `SELECT * FROM (...) AS _q LIMIT 200` 强制上限，会话设 `max_execution_time=3000`。异常与 0 行都不重试、不改写 SQL，直接回答"未查询到匹配数据"，并在响应里回传 `sql` 供人工核对。
- **结果呈现**：≤ 50 行时把结果交给模型生成一句中文说明加表格；> 50 行只给表格与"共 N 行，已展示前 200 行"。单元格内容只在结果区呈现，不作为指令类上下文回灌给模型，防止外部表格里的注入文本生效。
- **日志**：只记 `documentId`、`sheetIndex`、原因码、行列数、SQL 是否通过校验、异常类名；不打印单元格内容、查询结果与密钥。级别遵循仓库规约：工作表拒收记 warn，全部失败与安装失败记 error。

## Testing Decisions

- 解析器与建表网关分离：解析器只对外产出"表头判定结果 + 列元数据 + 行迭代器"，测试可在不碰 MySQL 的前提下断言判定规则。
- 样本不用二进制夹具：测试里用 Fesod 现场**写**一份 xlsx 到临时目录再读回来，覆盖百分比、千分位、日期、前导零文本、公式缓存值；`.xls` 另写一份做冒烟。
- 格式判定：`format_available=false` 时按 `numberValue` 原值落库；列名命中危险词或整列落在日期序列号区间时判 `FORMAT_UNKNOWN` 且不建表；`stripTrailingZeros` 对整数返回 `1E+2` 的退化要有专门用例，断言落库为 `100`。
- 建表与写入在测试边界替换为 fake 网关，断言：先 DROP 后 CREATE、批量 500、失败时回落 DROP 并置 FAILED、重跑幂等。
- 查询侧：AST 校验用纯函数单测覆盖拒绝路径（非 SELECT、未白名单表、多语句、系统库、`INTO OUTFILE`）；执行层用内存 H2 造两张 `x` 前缀表验证 LIMIT 包裹与 0 行响应。
- 端到端：一份两份工作表的 Excel 走完 UPLOADED → CONVERTED → CHUNKED → VECTOR_STORED，索引里出现两条工作表摘要块；再把工作表换成定不出表头的样本，断言文档级失败。
- 人工验收：拿真实业务 Excel 抽样核对 10 类格式（百分比、千分位、货币符号、日期、文本型数字带前导零、科学计数、负数括号、自定义格式串、公式缓存值、中文列名），逐格比对读出文本与 Excel 显示值，结论记入 ADR 的后果一节与工单 Comments。

## Out of Scope

- 非规整表：多级表头、合并单元格、小计 / 合计行、版式报表。
- 查询期"SQL 失败或 0 行 → 落回向量检索"的降级分支。
- 用摘要块做语义选表（本轮只用字面重叠）。
- 工作表级重试、失败重扫、管理端重跑入口。
- 增量重跑（按内容哈希跳过未变化的工作表）。
- 图表的读取、透视表展开、宏（`.xlsm`）。
- 鉴权、多租户隔离、表级权限。
- 数据库迁移工具、自动建表。

## Deferred Work

- 混合双路：非规整工作表转 Markdown 精细排版后走**分块**与**向量存储**，与规整表共用路由。
- 查询期降级：SQL 校验失败、执行失败或 0 行时改走语义检索，并在回答里标注"以下为原文检索结果"。
- 语义选表：用摘要块的 kNN 命中替代字面重叠。
- 表格问答并入 `/api/chat` 的统一路由（依赖检索切片落地）。
- 工作表级失败重试与证据复核界面。

## Further Notes

- 术语见 `GLOSSARY.md`（工作表、规整表、结构化表、表结构摘要）；选型理由与已知缺陷见 `docs/adr/0009-excel-structured-storage-and-query.md`。
- 前置切片：`.scratch/document-conversion/spec.md`（转换的跳过逻辑与本切片冲突，工单 02 一并修订）、`.scratch/document-chunking/spec.md`、`.scratch/vector-storage/spec.md`。
- 人工前置动作：建库 `know_tabular` 与两个账号——应用账号建表用、只读账号仅该库 `SELECT`；DDL 与建库语句一并写进 `sql/schema.sql`，仍由人工执行，不引入迁移工具。
- 本轮"完成"定义为：上传一份规整表 Excel 后，MySQL 出现对应物理表与元数据、MinIO 有摘要 Markdown、文档状态推进到 VECTOR_STORED；查询接口能对"合计多少 / 最大的五个"这类问题返回带 SQL 与表格的答案；非规整工作表被拒收且不影响其他工作表。
- 工单分解：01 解析与结构化落库，02 摘要 Markdown 接入摄取链（阻塞于 01），03 受控 Text-to-SQL 查询（阻塞于 01）。
