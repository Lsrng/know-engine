# Excel 规整表落 MySQL 并由受控 Text-to-SQL 回答

**规整表**（能定出一行表头、其下均为记录行的工作表）在**转换**阶段被复制成 MySQL 物理表 `x{documentId}s{sheetIndex}`：列名一律 `c1..cN`，所有列以 `TEXT` 存原值，中文原名、推断类型、单位与数字格式记在 `excel_column` 元数据里。同一张工作表另产出一份**表结构摘要** Markdown，沿用 ADR-0007 的块表与 ADR-0008 的索引进入 `know_chunks`，只承担"哪张表有什么列"的目录定位，不承担数值问答。查询侧由规则挑候选表，模型生成单条 SELECT，受只读账号、表名前缀白名单、3 秒超时与 200 行上限约束。

不把 Excel 直接塞进向量库的理由：embedding 把"华东区 2024 年 Q3 销售额"压成语义向量，模型没有任何手段求和、比较、排序或复核，只能靠召回片段猜，而 Excel 的价值恰在可计算。不走纯 Text-to-SQL 的理由：脏表头、合并单元格、小计行会让物理表建错，所以只对能规整化的工作表建表，定不出表头的一律拒收并留证据，不猜。

Considered Options: 窄表 EAV（sheet / column / cell）加每表一张视图——不用动态列，但逼模型写多表 JOIN，准确率会崩，且 EAV 上的视图性能差，否决；统一大宽表——列名冲突与 schema 漂移，否决；每文档独立 schema 或独立库——连接池与权限管理成本超出一个知识库服务该有的范围，否决；纯向量检索——数值问题系统性答错，否决为主路径，只保留目录索引；Apache POI 全量加载 `XSSFWorkbook`——5 万行 × 40 列约 200 万单元格、几百 MB 堆，并发上传有 OOM 风险，否决；阿里 EasyExcel——已进入维护模式，继任者 FastExcel 改名 Apache Fesod 并于 2026-11 毕业为顶级项目、API 一致，故直接用 Fesod 2.x 流式读，否决 EasyExcel；多轮自我纠错的 Text-to-SQL agent——延迟与不确定性大于收益，否决。

Consequences: **摄取**侧第一次需要动态 DDL，且物理表建在独立库 `know_tabular`——只读账号在该库只有 `SELECT`，应用账号负责建表，这样不必依赖表级通配授权就能隔开"可写"与"可读"；孤儿表由 `excel_sheet` 元数据级联 `DROP`，重跑先 `DROP TABLE IF EXISTS`。Fesod 继承两个已知缺陷：部分 xlsx 读不到样式（`dataFormatData` 为 `null`，"12.5%" 会退化成 `0.125`），需置 `format_available=false` 并在 SQL 侧提示换算；数字值带精度尾巴，落库前要 `stripTrailingZeros`。列名 ASCII 化让生成的 SQL 短且可读，代价是 SQL 无法阅读原表语义，靠列元数据与 prompt 的描述弥补。Excel 不上 MinerU，数据出网面没有扩大；摘要块仍经 Jina 出网，与 ADR-0008 相同的许可约束。
