# 3.x 能力增强开发计划

[返回 README](../README.md) · [配置参考](configuration.md) · [可选集成](integrations.md) · [迁移指南](migration-java17.md)

本计划描述 3.x 发布前后的能力补齐范围、分阶段内容、行为变化和验证方式。各项实施前以当时代码为准复核，完成后同步更新对应文档。

| 阶段 | 状态 |
| --- | --- |
| 1 至 3 | 已实现并合入 `master`，真实环境验证见[待验证项](#待验证项) |
| 4 | 审计日志、标签路由、RocketMQ 基础收发、异步事件、traceId 已实现，其余为候选 |

## 总体约束

- 新能力默认关闭，或默认行为与当前实现一致；已有接入方在不改配置的情况下，返回结构、日志内容、异常协议保持不变。
- 改变现有行为的项目在条目内以“行为变化”单独列出，并写入[迁移指南](migration-java17.md)。
- 阶段 1、2 在 `iminling-common` / `iminling-web`（2.x 的 `iminling-core`）内完成；阶段 3 新建 `iminling-redis` 模块，避免为 web 模块引入中间件依赖；阶段 4 仅为候选，逐项单独出方案。
- 能使用 Spring Boot、MyBatis 原生配置解决的能力不重复实现，只在文档中说明用法。

## 阶段 1：Web 基础能力

### 1.1 跨服务上下文传播

| 项目 | 内容 |
| --- | --- |
| 新增 | 包 `com.iminling.web.context`：`ContextHolder` 保存不可变字符串 Map 快照；`ContextPropagator` SPI 定义“从入站请求提取”和“向出站请求注入”；默认实现按配置的请求头白名单透传 |
| 入站 | 独立的 `ContextFilter` 提取白名单请求头，排在请求日志过滤器之前，请求结束后清理上下文并恢复原有 MDC 值；`CustomizeGlobalFilter` 与 `ThreadContext` 的现有 API 不受影响 |
| 出站 | 新增 OkHttp 拦截器，挂到默认 RestTemplate 与 Feign Client 共用的 OkHttp 客户端上 |
| 跨线程 | `ContextSnapshot.capture()` 与 `wrap(Runnable/Callable)`；可选注册 `TaskDecorator`（`@ConditionalOnMissingBean`）用于 `@Async`；可选写入 MDC |
| 配置 | `app.context.enabled=false`、`app.context.headers=[]`、`app.context.mdc=false`、`app.context.async=false` |
| 文档要求 | 入站请求头不做校验，必须由网关剥离外部伪造的同名头 |

### 1.2 HTTP 超时规则配置化

| 项目 | 内容 |
| --- | --- |
| 配置 | `@ConfigurationProperties("app.http.timeout")`：`enabled=false`，`rules[]` 包含 `host`（可选）、`service`（可选，Feign 用）、`path`（Ant 风格）、`method`（可选）、`connect` / `read` / `write`（Duration）；按声明顺序取第一条命中规则 |
| RestTemplate | 替换 `EnhanceRestTemplate.initUrl()` 的写死规则；每条规则的客户端由基础客户端 `newBuilder()` 派生，共享连接池、日志拦截器和上下文拦截器 |
| Feign | `CustomizeFeignClient` 按 `feignTarget().name()` 与路径匹配规则，命中时替换本次请求的 `Request.Options`；`write` 只对 RestTemplate 生效 |
| 行为变化 | 移除 `application.rest.timeout.enable` 及固定的 `GET /index` 规则；`UrlProperties` 由新的规则模型取代 |

### 1.3 堆栈精简

| 项目 | 内容 |
| --- | --- |
| 新增 | common 中的 `StackTraceFilter`：首帧必留；命中 include 保留，否则命中 exclude 丢弃；递归处理 `Caused by`；支持最大帧数；内置常见框架帧的 exclude 预设，include 由业务配置 |
| 接入 | 定时任务错误通知可选使用精简堆栈（`app.stack-trace.simplify.enabled=false`）；另提供 logback converter，仅在业务 `logback.xml` 显式引用时生效 |
| 默认行为 | 日志输出与通知内容不变 |

### 1.4 错误通知增强

| 项目 | 内容 |
| --- | --- |
| Web 异常通知 | `app.error.notice.web=false`；开启后在兜底 `Exception` 处理中通过 `ErrorNotifier` 调用 `SendNoticeService`，总开关与接收人沿用 `errorHandler.enable`、`error.notice.user` |
| 抑制窗口 | `app.notice.suppress-window`，默认 0 即不抑制；同一异常类型加堆栈首帧在窗口内只通知一次，下次通知附带被抑制次数；发送失败不占用窗口；定时任务、Web 与慢 SQL 通知共用 |
| 调试详情 | `app.error.debug.enabled=false`、`app.error.debug.header=X-Debug-Token` 与 `app.error.debug.token`；请求携带正确令牌时在响应中返回异常详情，令牌为空时不生效；开启后请求日志自动脱敏令牌头 |
| 不变项 | `errorHandler.enable`、`error.notice.user` 含义不变；兜底处理已只返回通用失败信息，不新增 SQL 脱敏逻辑 |

### 1.5 请求日志可配置

| 项目 | 内容 |
| --- | --- |
| 配置 | `app.log.request.enabled=true`、`exclude-paths` 与 `exclude-suffixes`（默认为当前列表）、`methods`（默认 GET/POST/PUT/DELETE）、`ignore-headers`（默认为当前列表）、`mask-headers=[Authorization]`、`max-body-length=2000`；出站请求日志另由 `app.log.http.*` 控制，默认同样截断 2000 字符并对 Authorization 打码，`HttpLog.full` 中的调用完整记录 |
| 解耦 | `GlobalInterceptor` 改用独立的 `app.web.interceptor.exclude-paths` / `exclude-suffixes`，默认值与当前列表一致；之后调整日志排除不再影响参数预读和登录/权限过滤器 |
| 清理 | 删除未实现的 `filters.log` 常量及文档中的相关说明 |

### 1.6 错误码模型

| 项目 | 内容 |
| --- | --- |
| 新增 | `com.iminling.web.constant.ErrorCode` 接口：`int getCode()`、`String getMessage()` |
| 通用码 | `MessageCode` 实现 `ErrorCode`，只保留通用码：`RESULT_OK(200)`、`RESULT_FAIL(500)`、`BAD_REQUEST(400)`、`UNAUTHORIZED(401)`、`FORBIDDEN(403)`、`NOT_FOUND(404)`、`METHOD_NOT_ALLOWED(405)`、`NOT_ACCEPTABLE(406)`，以及 token 类 `TOKEN_NULL` / `TOKEN_EXPIRED` / `TOKEN_ERROR` / `TOKEN_SIGNATURE_ERROR`、`PERMISSION_DENY`、`PARAM_ERROR` |
| 签名调整 | `ResultModel(ErrorCode)`、`ResultModel.fail(ErrorCode)`；`BizException(ErrorCode)` 与 `getErrorCode()`；`AuthorizeException(ErrorCode)` 与 `getErrorCode()`；`GlobalExceptionHandler` 按 `ErrorCode` 处理 |
| 行为变化 | 删除用户、文章、任务、系统模块等业务码及 `*_BEGIN` / `*_END` 区段标记；`INTERNET_ERROR_4xx` 更名为语义名称；`getMessageCode()` 更名为 `getErrorCode()`。业务按需自定义枚举实现 `ErrorCode` |
| 不变项 | 成功与默认失败的 code / message 取值不变；`AuthorizeException` 仍以错误码的 code 作为 HTTP 状态 |
| 文档 | 更新 `usage.md` 中的登录示例与异常说明；迁移指南给出常量对照表和自定义枚举示例 |

## 阶段 2：MyBatis-Plus 扩展

| 项目 | 内容 |
| --- | --- |
| 批量写 | `BatchMapper<T> extends BaseMapper<T>`：`insertBatch`（复用 MP 的 `InsertBatchSomeColumn`，不写逻辑删除列）、`upsertBatch`（MySQL `ON DUPLICATE KEY UPDATE`，冲突时逻辑删除、版本和自动填充字段保持原值，不回填自增主键）、`alwaysUpdateSomeColumnById`；注入器 `@ConditionalOnMissingBean(ISqlInjector)`，只影响继承 `BatchMapper` 的 Mapper；文档注明 `upsertBatch` 仅支持 MySQL 兼容数据库 |
| 慢 SQL | 独立的 `SlowSqlInterceptor` 计时，不受 `mybatis.sql.log` 开关影响；`mybatis.sql.slow-threshold` 默认不设置即关闭；达到阈值输出不含参数的 WARN，`mybatis.sql.slow-notice=true` 时走 1.4 的通知与抑制 |
| 仅文档说明 | 默认语句超时使用 MyBatis 原生 `default-statement-timeout`（事务超时由 MyBatis-Spring 自动应用）；连接池指标公共标签使用 Boot 原生 `management.metrics.tags` |

## 阶段 3：新模块 `iminling-redis`

依赖 `spring-boot-starter-data-redis`，Redisson 为可选依赖；模块独立引入，不影响只使用 web 模块的项目。

| 项目 | 内容 |
| --- | --- |
| 分布式锁 | `@DistributedLock(name, key, waitTime=0, leaseTime=-1, timeUnit=MILLISECONDS)`：key 为 SpEL，使用 `MethodBasedEvaluationContext`；`waitTime=0` 表示不等待，`leaseTime=-1` 表示看门狗续期；加锁失败默认抛 `LockAcquireException`，由 `LockFailureHandler` Bean 统一自定义，注解不提供单独的失败策略；锁切面在事务切面外层，事务提交后才释放；释放前判断 `isHeldByCurrentThread()`，释放失败只记录日志；编程式入口 `LockTemplate.execute(...)`；底层 `LockClient` 接口，默认 Redisson 实现 |
| key 前缀 | `app.redis.key-prefix` 作用于 RedisTemplate / StringRedisTemplate 的 key 序列化器，反序列化正确剥离前缀；Redisson 由业务在自己的 `Config` 上设置 `PrefixNameMapper`，本模块不自动处理；缓存前缀使用 Boot 原生 `spring.cache.redis.key-prefix` |
| JSON 序列化 | 基于 Jackson 3 `JsonMapper` 的 `RedisTemplate<String, Object>`，不启用 default typing；`@ConditionalOnMissingBean(name = "redisTemplate")` |
| 暂不包含 | 多 Redis 实例注册，有实际需求时单独立项 |

## 阶段 4：候选能力

以下各项逐项出方案，不随前三阶段实施。

| 候选 | 前置 |
| --- | --- |
| 审计日志：已实现，见[方案](plan/audit-log.md) | — |
| 异步事件：按名称隔离的有界线程池，执行前恢复上下文，已实现，见[方案](plan/async-event.md)；不处理事务阶段，同步监听使用 Spring 原生注解 | 1.1 |
| LoadBalancer 标签路由：已实现，见[方案](plan/tag-routing.md) | 1.1 |
| traceId：默认开启，基于上下文传播生成和传递，写入日志与响应头，不上报，已实现，见[方案](plan/trace-id.md) | 1.1 |
| RocketMQ：方法级监听、发送工具、收发扩展点与上下文传递已实现，见[方案](plan/rocketmq.md)；事务消息待单独出方案 | — |

不做多级缓存（本地缓存加 Redis 广播失效）：本地与 Redis 之间存在不一致窗口，失效广播丢失时旧值会保留到过期，复杂度与收益不相称。常规缓存使用 Spring Boot 原生的 Redis 或 Caffeine 缓存；个别热点数据由业务单独处理。

暂不做 xxl-job 自动注册：目前没有使用 xxl-job 的项目；常见实现依赖管理端登录后的内部接口，升级后容易失效，且需要在各服务配置管理员密码。多实例定时任务可使用 `@Scheduled` 加 `@DistributedLock`。有项目接入时按当时版本单独出方案。

## 验证与交付

- 单元测试覆盖有回归风险的逻辑：超时规则匹配、堆栈过滤规则、通知抑制窗口、`ErrorCode` 异常与返回映射、锁的获取/失败/释放语义、key 前缀序列化往返、上下文清理与跨线程传播。
- `integration-tests/consumer` 增加默认配置下行为不变的冒烟断言，以及开启上下文传播和超时规则后的调用验证。
- 批量写测试使用 H2 的 MySQL 模式，锁语义测试使用 Mockito 模拟 Redisson；没有 Testcontainers 测试，真实中间件行为见[待验证项](#待验证项)。
- 每个阶段使用独立分支，每项独立提交；阶段内全部完成且 `./mvnw clean verify` 与消费项目验证通过后进入下一阶段。
- 每项同步更新 `configuration.md`、`usage.md`、`integrations.md`；行为变化写入迁移指南。

### 待验证项

- 真实 MySQL 上 `upsertBatch` 的冲突更新及字段保留。
- 真实 Redis 与 Redisson 上的 key 前缀、锁互斥、看门狗续期和事务提交后释放。
- 带服务发现与负载均衡的 Feign 调用中的超时规则、上下文传播和标签路由。
- 真实 RocketMQ Broker 上的收发、重试、顺序消费、命名空间与上下文传递（`RocketMqBrokerTest`，需指定 NameServer 运行）。

## 实施顺序

1. 1.6 错误码模型：改动公共签名，最先完成，避免后续各项二次调整。
2. 1.5 请求日志配置化、1.2 超时规则配置化。
3. 1.1 上下文传播（1.2 的派生客户端需要接入其拦截器）。
4. 1.3 堆栈精简、1.4 错误通知增强。
5. 阶段 2，阶段 3。
