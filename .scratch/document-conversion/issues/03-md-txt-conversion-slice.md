# 03: TXT/MD 直通转换打通主链路

**Type:** task

**What to build:** 作为知识库管理员，我上传一份 TXT 或 MD 后系统自动把它视为已转换、状态变为 CONVERTED 且元数据指向原件对象键，无需第二个按钮；作为开发者，我在这条最窄路径上建立上传后投递任务、转换服务、引擎接口与状态推进的骨架，以便后续格式接入只替换实现。本票包含走 HTTP 边界的自动化测试，不依赖真实引擎或外部服务。

**Blocked by:** 01

**Status:** resolved

- [x] 上传 MD/TXT 成功后自动触发转换，不需要用户点第二个转换按钮
- [x] MD/TXT 不生成新的转换产物对象，`converted_object_key` 指向原件对象键，状态推进到 CONVERTED
- [x] 建立与引擎无关的转换接口：输入原件字节与元数据，输出 Markdown 字节；异步性封装在实现内部，接口本身不暴露引擎差异
- [x] 上传请求内只投递转换任务，转换计算在上传请求之外执行
- [x] 转换服务从对象存储读原件、写回产物、更新元数据状态，全程只存对象键不存完整 URL
- [x] xls/xlsx 上传仍被接受但转换器跳过，状态保持 UPLOADED
- [x] 转换失败时状态保持 UPLOADED 并记录日志，不引入 `CONVERTING` 或 `FAILED` 状态
- [x] 日志不打印密钥、请求体或文件内容
- [x] HTTP 边界的自动化测试覆盖：MD/TXT 自动转换并指针复用、xls/xlsx 跳过保持 UPLOADED、失败保持 UPLOADED；引擎在测试边界替换为 fake
- [x] 不改动上传接口契约与白名单

## Comments

已交付：`cn.gzhu.know.conversion` 下的 `ConversionRequest`、`DocumentConverter`、`ConversionTaskDispatcher` / `AsyncConversionTaskDispatcher`、`ConversionService`、`ConversionAsyncConfig`；`ObjectStorage` 增加读原件、`DocumentRepository` 增加按 ID 读取与更新；上传成功后投递任务。`ConversionFlowTest` 在 HTTP 边界覆盖 MD/TXT 直通、xls/xlsx 跳过与失败保持 UPLOADED，引擎以 fake 替换。`mvn test` 全量通过（26 项）。
