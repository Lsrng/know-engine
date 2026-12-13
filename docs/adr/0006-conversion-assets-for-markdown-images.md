# 转换产物携带 Markdown 引用的图片资产

MinerU 的 `full.md` 用相对路径引用 zip 内 `images/` 目录的图片（如 `![](images/<sha256>.jpg)`）。原实现只从 zip 里取 `full.md`、丢弃其余条目，写出的 Markdown 在存储里指向 `converted/{id}/images/<file>` 这个并不存在的对象，图片永久丢失且无法补救——原件里的图片只能从 MinerU 返回的 zip 得到。因此转换产物从"一个 Markdown 字节数组"改为"Markdown + 附属文件集合"：`DocumentConverter.convert` 返回 `ConversionResult(markdown, assets)`，`ConversionAsset(name, bytes)` 的 `name` 是相对转换产物目录的路径，MinerU 实现取 zip 内与 `full.md` 同级的 `images/**`，Tika 实现返回空集合（Tika 不提取图片，本次不改其行为）。

Considered Options: 给引擎注入 `ObjectStorage` 让它自己写图片——引擎会知道 bucket 与 documentId，落库策略泄漏到实现里，否决；让 `convert` 返回原始 zip 由服务解包——把 MinerU 的压缩包格式泄漏到 `ConversionService`，也否决；把图片转成 base64 内联进 Markdown——后续分块与向量化要处理巨型文本，否决。键布局选 `converted/{id}/images/{name}` 而非加 `assets/` 前缀，是为了让 Markdown 与图片保持 MinerU 原始的相对关系，正文一个字节都不用改写。

Consequences: 只有 `images/**` 落库，zip 里的 `*_middle.json`、`*_layout.pdf` 等条目继续丢弃；未被正文引用的图片也照存，省掉解析 Markdown 引用关系的代码。写入顺序是先附属文件、后 Markdown、最后回填元数据，失败时文档保持 UPLOADED，已写入的图片对象不清理——图片名是内容 hash，重跑覆盖同名，孤儿对象留给删除文档时按前缀清。超过 200 页的文档按 `page_ranges` 拆成多份提交后合并，各分片的 `images/` 合并到同一前缀；同名即同内容，万一同名不同内容，`ConversionService` 记 `warn` 后覆盖，暂不做前缀重命名与引用改写。附带后果：转换产物的完整性从此依赖"存储里 Markdown 的相对引用可解析"，读取通道（转换产物预览接口或预签名 URL）不在本切片内。
