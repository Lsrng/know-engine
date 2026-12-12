## Agent skills

### Issue tracker

Issues and specs live as local markdown files under `.scratch/`. See `docs/agents/issue-tracker.md`.

### Triage labels

The five canonical triage roles use their default label strings (`needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`). See `docs/agents/triage-labels.md`.

### Domain docs

Single-context layout: `GLOSSARY.md` and `docs/adr/` at the repo root. See `docs/agents/domain.md`.

## 提交规则

代码提交只能由用户手动操作。AI 助手不得执行 `git commit`、`git push` 或任何改写提交历史的操作；每次实现完成后，只需将建议的 commit 信息（标题与正文）提供给用户，由用户自行提交。

## 日志规约（always applied）

- 统一用 SLF4J：每个类声明 `private static final Logger log = LoggerFactory.getLogger(Xxx.class);`。禁止 `System.out` / `printStackTrace` / 自建日志封装，禁止为日志新增 AOP、拦截器或 Filter。
- 只记非敏感信息：不打印密钥、请求体、文件内容；失败日志只记异常类名（`ex.getClass().getSimpleName()`）与必要业务标识（如 `documentId`）。
- 级别语义：`error` = 最终失败或补偿失败、需人工介入（如转换失败、补偿失败、模型调用失败、bucket 初始化失败、任务提交失败）；`warn` = 有补偿或可恢复的失败、客户端输入类失败；`info` = 正常流程分支（如跳过转换）。
- 日志配置集中在 `src/main/resources/logback-spring.xml`，控制台 + 文件双 appender，按天轮转保留 14 天。不接日志采集/监控/告警，不引入 MDC/requestId；跨日志定位复用 `documentId` 等业务标识。
- 新增日志点时优先补失败/补偿路径的缺口，不添加 Controller 入口的"请求开始/结束"访问日志。

### 日志 review checklist

- [ ] 新增日志是否只含异常类名与非敏感业务标识，不含密钥、请求体、文件内容？
- [ ] 级别是否符合 error / warn / info 的语义分界？
- [ ] 失败路径（含补偿失败、异步任务失败）是否都有日志？
- [ ] 是否复用了 SLF4J 声明方式，没有引入新的日志框架或 AOP/Filter/MDC？
