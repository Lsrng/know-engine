# 07: 转换在 MinerU 轮询/下载阶段失败，文档停在 UPLOADED

**Type:** bug

**What to build:** 上传后转换偶发失败，MinIO 里没有 `converted/` 产物、库里 `converted_object_key` 为空，且因为没有重试入口，文档会永久停在 UPLOADED。本票修掉传输层的两个确定性缺陷，并把失败原因记进日志，使下一次失败可定位。

**Blocked by:** 04, 06

**Status:** ready-for-human

- [x] `ConversionFailureException` 携带 `detail`（HTTP 状态码 / MinerU 业务码），`ConversionService` 在失败日志里输出，不含请求体、URL、密钥
- [x] HTTP 客户端跟随重定向：MinerU 的 `full_zip_url` 可能是 302 到实际存储地址，原先直接当失败
- [x] 轮询期间 `data` 为空或 `extract_result` 缺失视为"尚未就绪"继续轮询，不再直接判 REQUEST_FAILED
- [x] `state=failed` 时 detail 记为 `state=failed`
- [x] 回归测试：302 重定向、首个轮询 `data:null`、两种 zip 布局、图片引用可解析；均验证过在未修复时变红
- [ ] 用真实 MinerU 重跑一次确认上游原因（需要 `MINERU_API_TOKEN`，只在启动应用的 shell 里）
- [ ] 存量停在 UPLOADED 的文档（3、4、5、6、9）重新上传或重跑转换

## Comments

现场证据：`converted/` 下只有 doc 7、doc 8 两个 Markdown；doc 9 与 doc 8 是同一份 `Java八股文介绍.pdf`，doc 8 在 11:13 转换成功，doc 9 在 11:30:05 记 `reason=REQUEST_FAILED` 后停在 UPLOADED。说明协议与实现能跑通，失败发生在轮询或 zip 下载阶段，而当时的日志只有 reason 名，把状态码丢掉了。

诊断探针（`target/probe/Probe.java`，一次性、不进主代码）用配置里的 `${MINERU_API_TOKEN}` 请求时拿到 HTTP 401 `user authenticate failed`——该环境变量只在启动应用的 shell 里，探针本身不构成证据。因此本票先修确定性缺陷 + 补齐可观测性，上游具体错误等重启后的下一次真实上传给出 `detail`。
