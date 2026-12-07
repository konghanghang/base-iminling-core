# 标签路由方案

[返回 README](../../README.md) · [接入说明](../integrations.md#标签路由) · [开发计划](../development-plan.md)

Feign 调用按请求标签选择服务实例，用于灰度发布和联调环境隔离。代码在 `iminling-web` 的 `com.iminling.web.routing` 包。

## 规则

| 请求 | 选择顺序 |
| --- | --- |
| 带标签 | 同标签实例 → 正式实例 → 报“无可用实例” |
| 不带标签 | 正式实例 → 报“无可用实例” |

正式实例指 metadata 中没有标签的实例。任何请求都不会转到其他标签的实例。

请求没有标签时，使用本实例在注册中心 metadata 中的标签，使灰度实例上定时任务等发起的调用也留在灰度链路。

## 实现

1. `ContextFilter` 从入站请求读取标签请求头，写入 `ContextHolder`。
2. `TagRequestInterceptor` 在选择实例之前把标签写入 Feign 请求。OkHttp 拦截器在选择实例之后才执行，不能用于这一步。
3. `TagServiceInstanceListSupplier` 包装 LoadBalancer 已有的实例列表并按规则筛选，之后仍由原来的负载均衡策略选择。

## 取舍

- **不使用自带的 Hint**：它对不带标签的请求返回全部实例，正式流量会进入灰度实例。
- **不做打分**：只有一个标签，结果只有符合和不符合。需要同时按多个标签选择时再考虑。
- **依赖上下文传播**：未开启 `app.context.enabled` 时启动失败，避免标签中途丢失却没有提示。
