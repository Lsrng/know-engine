# 02: 引擎对比实验并定案

**Type:** research

**What to build:** 作为开发者，我用一次性对比实验在公开样本和真实文档上比较 Apache Tika 4.x 与 MinerU 在线 API 的转换输出，把选定引擎与理由写成 ADR，以便后续转换实现有明确且可追溯的选型依据。实验代码是一次性 throwaway，不进主代码；本票不实现正式的转换器。

**Blocked by:** None (can start immediately).

**Status:** resolved

- [x] 用官方公开样本分别跑通 Tika 4.x 与 MinerU 精准解析 API（`/api/v4`）两条路径，产出可供人工比对的 Markdown 样本
- [x] 用户提供 1–2 份真实代表文档后，对同一份文档分别跑两个引擎，产出对比样本
- [x] 固定对比维度并有逐项记录：标题/列表层级、表格网格与跨页、阅读顺序、公式、扫描件 OCR、耗时、消耗页数（OCR 无扫描件样本，记录为未验证）
- [x] 实验代码放在临时目录（如 `target/bakeoff/`），不进入主代码树；不新增正式依赖之外的运行时依赖
- [x] 实验过程不把密钥写入仓库，日志不打印密钥或文件内容
- [x] 在 `docs/adr/` 新增一份引擎选型 ADR，写明选定引擎、对比证据摘要、被否决方案与否决理由
- [x] ADR 记录 MinerU 出网决策：调用 API 不触发"标注使用 MinerU"义务，以及上线前需书面确认数据留存与不训练条款
- [x] 结论同步回 spec 的引擎选型决策段

## Comments

用户材料：`src/main/resources/docs/r7-product-manual-20250123.pdf`（342 页，48MB），MinerU token 仅通过环境变量传入实验脚本。公开样本用 MinerU 官方 demo PDF。

结论：选 MinerU pipeline。公开样本 Tika 5.4s / 0 标题 / 0 表格 / 0 图片 / 0 公式，MinerU 18.4s / 18 标题 / 5 表格 / 8 图片 / 81 公式；真实手册 Tika 3.6s / 0 标题 / 0 表格 / 0 图片，MinerU 分两段（1–170、171–342）约 275s / 1,849 标题 / 93 表格 / 438 图片 / 35 行内公式。实测单次上限 200 页（文档宣称 600）。MinerU vlm 在公开样本上失败，未采用。ADR：`docs/adr/0004-mineru-for-document-conversion.md`。
