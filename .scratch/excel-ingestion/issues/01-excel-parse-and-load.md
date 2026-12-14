# 01: Excel 规整表解析与结构化落库

**Type:** task

**What to build:** 作为知识库管理员，我希望上传的 Excel 每张规整工作表都变成一张可查询的 MySQL 表加一份列元数据，重跑不重复、出错能看到原因。

**Blocked by:** 无

**Status:** ready-for-human

- [x] 引入 `org.apache.fesod:fesod-sheet:2.0.1`，POI 仅作传递依赖
- [x] 逐工作表流式读取（第一遍前 100 行判定，第二遍写入），不缓存整表
- [x] 表头判定与列类型推断抽成纯函数：`HEADER_NOT_FOUND`、`COLUMN_TYPE_INCONSISTENT` 两个原因码
- [x] 列元数据：物理列 `c1..cN`、中文原名、`inferred_type`、单位、格式串、`format_available`、样例行；`format_available` 必须每列都落库，它是格式兜底的唯一依据
- [x] 值统一存显示文本；`dataFormatData` 缺失时存 `numberValue` 原值并置 `format_available=false`；数值一律 `stripTrailingZeros().toPlainString()`，防整数退化成 `1E+2`
- [x] `FORMAT_UNKNOWN` 拒收：`format_available=false` 且（列名命中 `率|比|占比|百分比|折扣|涨幅`，或整列是 20000–60000 之间的整数、疑似日期序列号）→ 该工作表 FAILED、不建表、留证据
- [x] 每个文件记一条汇总日志：`format_available=false` 的列数与占比，不含单元格内容
- [x] 物理表建在独立库 `know_tabular`（`x{documentId}s{sheetIndex}`，`row_no` 主键 + `c1..cN TEXT`），重跑先 `DROP TABLE IF EXISTS`
- [x] 批量写入 500 行/批；中途失败 `DROP TABLE` 并置 FAILED（`INSTALL_FAILED`）
- [x] `excel_sheet` / `excel_column` 的 DDL 追加进 `sql/schema.sql`，并在落库层写入 `READY` / `FAILED` 与 `evidence`
- [x] 阈值走配置 `excel.max-rows`（50000）、`excel.max-columns`（40），超限记 `TOO_MANY_ROWS` / `TOO_MANY_COLUMNS`
- [x] 隐藏工作表跳过、空工作表记 `EMPTY_SHEET`，均不影响同文档其他工作表
- [x] 测试：规整表落表、脏表 FAILED、超限 FAILED、`FORMAT_UNKNOWN` 拒收、`1E+2` 退化落成 `100`、重跑幂等；样本由 Fesod 现场写 xlsx 生成，不提交二进制
- [x] 日志只记 `documentId`、`sheetIndex`、原因码、行列数与异常类名，符合仓库日志规约

## Comments

方案见 `.scratch/excel-ingestion/spec.md` 与 `docs/adr/0009-excel-structured-storage-and-query.md`。本工单只做到"表与元数据就绪"，摘要 Markdown 与状态推进在 02，查询在 03。

### 实现记录（2026-12-14）

代码落在 `cn.gzhu.know.excel`：解析边界 `ExcelSheetParser` / `FesodSheetParser`，判定纯函数 `SheetHeaderDetector`，单元格渲染 `CellValues`，建表网关 `SheetTableGateway` / `MybatisSheetTableGateway`（SQL 由 `SheetTableMapper` + `SheetTableSqlProvider` 生成），元数据 `ExcelSheetStore` / `MyBatisExcelSheetStore`，编排 `ExcelSheetIngestor`。`mvn test` 全绿（104 个用例，其中 excel 包 46 个）。

与工单/spec 字面有出入、需要复核的三处：

1. **版本号**：Maven Central 上没有 `2.0.1`，实际版本号是 `2.0.1-incubating`，`pom.xml` 用后者。
2. **未接入上传链路**：`ConversionService` 仍是 `SKIPPED_EXTENSIONS`，`ExcelSheetIngestor` 目前无生产调用方——转换分支要等 02 产出摘要 Markdown 才能回填 `converted_object_key`。
3. **文档级失败日志**：`parser.sheets()` 读不动整个工作簿时异常直接上抛，没有在本类记日志；spec 把"所有工作表失败 → 文档保持 UPLOADED 并记 error"放在文档级，归 02 的转换分支处理。

写入侧按 spec 走 MyBatis-Plus 动态 SQL：表名与列数运行时才确定、没有实体可映射，因此用 `@UpdateProvider` / `@InsertProvider` 拼 DDL 与 `INSERT`，批量写入靠 `<foreach>` 展开成一条多值 INSERT（500 行一次往返，40 列时占位符 2 万，远低于 MySQL 上限）。表名在进入 SQL 前按 `x\d+s\d+` 校验，列名由服务生成。

实现期新增的三条兜底（工单未写、但漏了会丢数据或留脏表）：

- 隐藏工作表改用 `sheetList()` + `isHidden()` 过滤，不用 `ignoreHiddenSheet(true)`——后者会把可见表的 `sheetNo` 重排，物理表名与按序号读取都会错位。
- 第二遍写入遇到表头分析范围外的非空列（第 100 行之后才出现的列）整表拒收（`COLUMN_TYPE_INCONSISTENT`），不静默截断。
- 重跑时上一轮 READY、本轮已消失或被隐藏的工作表，其物理表按 `excel_sheet` 元数据级联删除，避免孤儿表。

已知限制：格式串为 `General` 的列仍记 `format_available=true`，因为格式确实读到了、只是说"没有格式"；因此一个把 `0.125` 存成普通数字、列名又写着"率"的工作表不会被 `FORMAT_UNKNOWN` 拦下。`FORMAT_UNKNOWN` 只覆盖 `dataFormatData` 整体缺失的情形，与 spec 的定义一致。

`excel_sheet` / `excel_column` 的 DDL 在本工单开工前已在 `sql/schema.sql`，本次未改动，字段与实体逐一对齐。

### 待人工验收

spec 的"人工验收"一项仍待做：拿真实业务 Excel 抽样核对 10 类格式（百分比、千分位、货币符号、日期、文本型数字带前导零、科学计数、负数括号、自定义格式串、公式缓存值、中文列名），逐格比对读出文本与 Excel 显示值，结论记入 ADR 的后果一节。
