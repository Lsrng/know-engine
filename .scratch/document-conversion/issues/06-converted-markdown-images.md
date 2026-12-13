# 06: 转换产物带上 Markdown 引用的图片

**Type:** bug

**What to build:** 作为知识库管理员，我希望转换后的 Markdown 里引用的图片能在存储里取到，而不是一片破图；作为后续分块/检索的开发者，我希望拿到 Markdown 时它引用的图片资产已经在同一前缀下，以便不用回源重新解析。本票只改 MinerU 链路，Tika 保持原行为、只适配接口签名。

**Blocked by:** 04, 05

**Status:** resolved

- [x] `DocumentConverter.convert` 返回 `ConversionResult(markdown, assets)`，`ConversionAsset(name, bytes)` 的 `name` 是相对转换产物目录的路径
- [x] MinerU 实现解析 zip 时保留与 `full.md` 同级的 `images/**`，其余条目（全文 JSON、版面 PDF）继续丢弃
- [x] 图片对象键为 `converted/{id}/images/{name}`，与 Markdown 同前缀，正文不做任何改写
- [x] 写入顺序为先附属文件、后 Markdown、最后回填元数据；失败保持 UPLOADED，已写入的图片对象不清理
- [x] 分片合并时同名图片覆盖写入；同名不同内容记一条 `warn`，日志只含 documentId 与资源名
- [x] 兼容 zip 根目录与带顶层目录两种布局
- [x] Tika 实现返回空 assets，不提取图片、不改变输出
- [x] 回归测试：Markdown 里每个图片引用都能按相对路径在存储里取到；两种 zip 布局各覆盖一次；zip 里的 JSON 不成为产物
- [x] 不实现转换产物读取接口、预览或预签名 URL

## Comments

已交付：新增 `ConversionAsset` / `ConversionResult`，`DocumentConverter` 契约改为返回完整产物；`MineruDocumentConverter` 先扫一遍 zip 定位 `full.md` 条目以得到目录前缀，再按该前缀收集 `images/**`，多分片合并时汇总 assets；`ConversionService` 先写 assets 再写 Markdown，内容类型按后缀推断。`MineruImageFidelityTest` 用本地 HTTP 桩跑真实 MinerU 协议与真实 zip 解析路径，断言正文引用可解析；`ConversionFlowTest` 增加附属文件落库用例。`mvn test` 全量 35 项通过。
