# 对外接口按客户定制方案

[返回 README](../../README.md) · [脚本能力方案](script-engine.md) · [可选集成](../integrations.md)

对外 HTTP 接口的请求和响应可以按客户用 Groovy 脚本定制，controller 不需要修改。新增定制只需发布脚本和绑定并刷新，不需要发版。

## 范围

| 项目 | 口径 |
| --- | --- |
| 适用 | Spring MVC 的 JSON 接口，`@RequestBody` 与 `@EnableResolve` 均可 |
| 不处理 | 文件上传下载、表单请求、SSE 等流式响应、静态资源 |
| 开关 | `app.script.api.enabled`，默认关闭，按服务开启 |

## 处理流程

1. 请求带内部请求头：直接放行，不查脚本。
2. 从 query 或请求头取 appKey；没有，或出现多个不同的值时放行，由默认流程验签。
3. 匹配 controller 接口，得到接口标识，格式为 `POST /v1/task/{id}`；匹配不到则放行。
4. 业务实现的 `ApiCustomerResolver` 把 appKey 换成客户标识；账号不存在或已停用时返回 null，放行。
5. 按“接口 + 客户”、“客户”的顺序查找脚本；没有脚本则放行，不读取请求体。
6. 执行请求脚本，用返回的 query 和 body 继续后续过滤器、参数绑定、校验和 controller。
7. 脚本实现了响应处理时，改写 JSON 响应；同一次请求的两个阶段使用同一个脚本版本。

“放行”指按原流程处理，行为与未开启时一致。

## 内部调用

`iminling-web` 在默认 RestTemplate 和 Feign Client 的出站请求上添加内部请求头（`app.internal-call.*`，默认开启）。

- 自建的 OkHttp、RestTemplate、Feign Client 和非 Java 服务需要自行添加，否则会被当作客户请求。
- 先升级调用方，再在服务端开启脚本处理。
- 该请求头只决定是否跳过脚本，不能作为鉴权依据。有网关时应在入口删除外部传入的同名头。

## 验签

有脚本时由脚本负责验签和解密，返回结果必须二选一：

| 结果 | 含义 |
| --- | --- |
| `ApiRequestResult.verified(body)` | 脚本已验签；业务验签过滤器用 `ApiScriptRequests.isVerified(request)` 判断后跳过 |
| `ApiRequestResult.useDefaultVerification(body)` | 仍由业务默认流程验签；默认流程看到的是改写后的 body 和 query |

appKey 会出现在 URL 中，不是秘密。没有返回结果时拒绝请求，避免遗漏验签。业务验签过滤器必须排在脚本过滤器之后；已验签的请求，客户身份必须取自 `ApiScriptRequests.customer(request)`，不能再从请求体等位置读取。

脚本实现了响应处理时，`text/plain` 或未声明类型的流式响应会缓存到结束才返回。

## 失败处理

| 情况 | 处理 |
| --- | --- |
| 请求脚本报错、超时、编译不过、线程占满 | HTTP 500 与统一失败格式，不进入 controller |
| 响应脚本失败 | HTTP 500 与统一失败格式，不返回原始响应，避免把应加密的内容以明文返回 |
| 脚本主动拒绝 | 按 `ApiRequestResult.reject(status, body)` 返回 |

具体原因只写日志，可选发送告警，不返回给客户。响应脚本失败时业务已经执行，创建类接口需要自行防重复提交。

## 线程与隔离

请求线程会等待脚本执行，需要的线程数约为“每秒调用次数 × 平均耗时（秒）”，请求和响应各算一次，再留一倍余量；超过 Tomcat 最大线程数没有意义。

- 线程数、队列长度、超时可按扩展点配置（`app.script.points`），注解值作为默认值，重启后生效。
- 单个客户同时执行和排队的调用数不超过线程数的一定比例（默认 0.5），超出时只拒绝该客户；设为 1 表示不限制。
- 脚本可以调用绑定中声明过的域名，耗时计入超时。
