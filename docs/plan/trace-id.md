# traceId 方案

[返回 README](../../README.md) · [用法](../usage.md#traceid) · [开发计划](../development-plan.md)

目标是让日志能按一次请求串起所有服务和线程，不做链路上报。

## 口径

| 项目 | 口径 |
| --- | --- |
| 方式 | 基于现有上下文传播，请求头 `X-Trace-Id`，不引入 Micrometer Tracing 或 Agent |
| 生成 | 依次取 `X-Trace-Id`、`traceparent` 的 trace-id，都没有时生成 32 位十六进制 |
| 传递 | 默认 RestTemplate、Feign、RocketMQ、异步事件、`ContextSnapshot` 与开启 `app.context.async` 的 `@Async` |
| 日志 | MDC `traceId`，Spring Boot 默认日志格式自动输出 |
| 响应 | 每个响应带 `X-Trace-Id` |
| 开关 | 默认开启，`app.trace.enabled=false` 关闭 |

## 实现

- `TracePropagator` 作为一个 `ContextPropagator`：读取时没有就生成，所以入站请求、无 traceId 的消息都会得到新值。
- `ContextHolder` 写入或清理时同步 MDC 的 `traceId`，快照恢复、MQ 消费、异步事件不需要单独处理日志。
- 定时任务：本库提供的调度器为每次执行生成新的 traceId。

## 取舍

- **不用 Micrometer Tracing**：只需要日志关联；它与现有上下文传播是两套机制，默认客户端、RocketMQ、线程池都要重复适配。以后需要上报时再引入。
- **兼容 `traceparent`**：网关或其他系统使用 W3C 标准时也能串起来。
