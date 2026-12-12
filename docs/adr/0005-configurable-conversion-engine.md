# 用配置项切换转换引擎，默认 MinerU

ADR-0004 选定 MinerU 作为生产引擎，但对比实验里的 Tika 路径无法走系统 HTTP 链路验证。现增加 `conversion.engine=tika|mineru` 配置项，默认 `mineru`；两个转换器各自用 `@ConditionalOnProperty` 注册，任一时刻只有一个 `DocumentConverter` bean。Tika 仅作为本地验证/对比引擎，不改变生产默认与 ADR-0004 的质量结论。

Considered Options: 把两个实现都注册为 bean，再用 `@Qualifier` 或 Map 在运行时选择——支持不重启切换，但本轮没有运行时切换需求，且会让 `ConversionService` 承担选择职责；否决。用 Spring profile 或另开分支切换——会分裂配置与部署流程，否决。

Consequences: 切换引擎需要重启应用；非法值会导致启动时没有 `DocumentConverter` bean 而失败，作为 fail-fast 处理。Tika 实现直接沿用实验脚本的进程内 `AutoDetectParser + ToMarkdownContentHandler`，不引入 fork/Pipes、OCR 或分块，输出结构与 MinerU 不对齐；Tika 依赖随应用一起打包，但只在选中时真正调用。MinIO 传递依赖的 `commons-compress` 1.24.0 会使 Tika 4.2.0 的文档检测失败，因此在 `dependencyManagement` 中固定为 Tika 所需的 1.28.0。
