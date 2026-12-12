# 05: 可配置的转换引擎开关

**Type:** task

**What to build:** 作为开发者，我用 `conversion.engine=tika|mineru` 在系统 HTTP 链路里切换转换引擎，默认 MinerU，以便本地验证 Tika 路径而不改变生产行为。

**Blocked by:** None.

**Status:** resolved

- [x] 新增 `TikaDocumentConverter implements DocumentConverter`，沿用对比实验的进程内 `AutoDetectParser + ToMarkdownContentHandler`
- [x] MinerU 与 Tika 分别用 `@ConditionalOnProperty` 注册，MinerU 带 `matchIfMissing = true`，任一时刻只有一个 `DocumentConverter` bean
- [x] `ConversionService` 保持单参注入，不加 `@Qualifier`
- [x] 主配置与示例配置增加 `conversion.engine`，默认 `mineru`；测试配置不写，靠 `matchIfMissing` 走 MinerU
- [x] 非法值按 fail-fast 处理，不额外做枚举校验
- [x] 主 `pom.xml` 增加 `org.apache.tika:tika-parsers-standard-package:4.2.0`（`<type>pom</type>`）正式依赖，并在 `dependencyManagement` 固定 `commons-compress` 1.28.0
- [x] 日志只记异常类名，不打印文件内容
- [x] 新增 `ApplicationContextRunner` 测试，覆盖默认/MinerU/Tika 三种配置的 bean 类型与数量
- [x] 新增 ADR-0005 修订 ADR-0004，spec 引擎选型段同步

## Comments

`mvn test` 全量通过（32 项）。另用公开样本手工验证 Tika 正式转换器输出 48,755 字符。Tika 实现不走 fork/Pipes、不加 OCR/分块，输出结构不与 MinerU 对齐；切换需重启应用。代码审查后补充了转换失败日志的根因类名，避免包装异常掩盖真实原因。
