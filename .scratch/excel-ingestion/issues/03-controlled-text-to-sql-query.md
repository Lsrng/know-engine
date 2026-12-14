# 03: 受控 Text-to-SQL 表格问答接口

**Type:** task

**What to build:** 作为业务同事，我希望问"华东区 2024 年 Q3 销售额多少"时系统真的去算，并告诉我用了哪张表、哪条 SQL，让我自己能复核。

**Blocked by:** 01（本目录）

**Status:** ready-for-agent

- [ ] `POST /api/tabular/query`：请求 `{"question"}`，响应 `{answer, sql, columns, rows, rowCount, truncated, tables}`
- [ ] 候选表选取：`excel_sheet.status='READY'` 且表名或列原名与问题字面重叠，超 5 张按重叠度截断，无候选直接回答"未找到可回答该问题的表格"
- [ ] prompt 带等价 `CREATE TABLE` 描述（列键 + 原名 + 类型 + 单位）与 3 行样例，样例截断 40 字符并剔除换行与反引号
- [ ] JSqlParser 校验：单条 Select、表名命中白名单、禁系统库与 `INTO OUTFILE`、禁多语句
- [ ] 独立只读数据源 `tabular.ro.*` + `JdbcTemplate`，账号在 `know_tabular` 库仅有 `SELECT`
- [ ] 外层 `SELECT * FROM (...) AS _q LIMIT 200` 强制上限，会话 `max_execution_time=3000`
- [ ] 异常与 0 行不重试、不改写 SQL，返回"未查询到匹配数据"并回传 `sql` 供人工核对
- [ ] 结果呈现：≤ 50 行交模型生成一句说明加表格；> 50 行只给表格与"共 N 行，已展示前 200 行"
- [ ] 单元格内容只作结果区呈现，不作为指令类上下文回灌给模型
- [ ] 测试：校验拒绝路径（非 SELECT、未白名单表、多语句、系统库、`INTO OUTFILE`）、H2 验证 LIMIT 包裹与 0 行响应、注入文本不生效
- [ ] 日志只记是否通过校验、命中表数与异常类名，不打印 SQL 结果与单元格内容

## Comments

查询期降级（SQL 失败落回向量检索）与语义选表属于后续拓展，见 spec 的 Deferred Work；本工单不做重试与自我纠错。
