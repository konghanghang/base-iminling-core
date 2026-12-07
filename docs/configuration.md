# 配置参考

[返回 README](../README.md) · [功能与用法](usage.md) · [可选集成](integrations.md)

本页对应当前 `3.x` 实现，只列出代码实际读取或判断的配置项。业务项目自行配置数据源、服务发现和框架原生参数。

## 本库读取的配置项

| 配置项 | 类型 / 默认值 | 作用与生效条件 |
| --- | --- | --- |
| `filters.login` | 字符串，`enable` | 只有值恰好为 `enable` 才加入业务 `LoginFilter` Bean；设置 `disable` 关闭。不是布尔配置 |
| `filters.auth` | 字符串，`enable` | 同上，控制业务 `AuthFilter` Bean |
| `app.customize.feign` | 布尔，`true` | 在 Feign 和 LoadBalancer 类存在时启用整组 Feign 自动配置；`false` 同时关闭本库的 Client、Decoder 和 MVC 接口排除扩展 |
| `mybatis.sql.log` | 布尔，`true` | MyBatis-Plus 自动配置生效时注册 SQL 日志拦截器 |
| `mybatis.sql.slow-threshold` | Duration，未配置 | 配置后注册慢 SQL 拦截器，执行耗时不低于该值时输出 WARN 日志；与 `mybatis.sql.log` 无关 |
| `mybatis.sql.slow-notice` | 布尔，`false` | 慢 SQL 同时通过 `ErrorNotifier` 发送通知，受错误通知开关、接收人和抑制窗口约束 |
| `mybatis-plus.refresh-mapper` | 布尔，`false` | 启用开发期 XML mapper 热加载；要求 MyBatis-Plus 及 `SqlSessionFactory` 可用 |
| `mybatis-plus.refresh-mapper-interval` | 整数，`5` | 热加载扫描间隔，单位秒；必须大于 0，仅启用热加载时读取 |
| `app.http.timeout.enabled` | 布尔，`false` | 启用按规则覆盖 HTTP 超时，作用于默认 RestTemplate 与 Feign Client |
| `app.http.timeout.rules` | 列表，空 | 超时规则，见 [HTTP 超时规则](#http-超时规则) |
| `app.log.request.enabled` | 布尔，`true` | 关闭后不再缓存正文、不输出 Servlet 请求日志；请求上下文仍会设置和清理 |
| `app.log.request.exclude-paths` | Ant 路径列表，见下文默认值 | 不输出日志的路径，匹配不区分大小写 |
| `app.log.request.exclude-suffixes` | 后缀列表，见下文默认值 | 不输出日志的后缀，直接按 `endsWith` 判断 |
| `app.log.request.methods` | 列表，`GET, POST, PUT, DELETE` | 输出日志的请求方法 |
| `app.log.request.ignore-headers` | 列表，常见浏览器头 | 不输出的请求/响应头，不区分大小写 |
| `app.log.request.mask-headers` | 列表，`Authorization` | 输出时以 `******` 替换值的请求/响应头；配置后替换默认值，仍需打码时要包含 `Authorization`；开启调试详情时自动包含调试令牌头 |
| `app.log.request.max-body-length` | 整数，`2000` | 响应日志中请求体、响应体各保留的字符数，不能小于 0 |
| `app.log.http.enabled` | 布尔，`true` | 默认 RestTemplate 与 Feign Client 是否输出出站请求日志 |
| `app.log.http.max-body-length` | 整数，`2000` | 出站日志中请求体、响应体各保留的字符数；`HttpLog.full` 中的调用不截断 |
| `app.log.http.mask-headers` | 列表，`Authorization` | 出站日志中以 `******` 替换值的头；配置后替换默认值 |
| `app.web.interceptor.exclude-paths` | Ant 路径列表，与日志默认值相同 | 不经过本库参数预读及业务登录/权限过滤器的路径 |
| `app.web.interceptor.exclude-suffixes` | 后缀列表，与日志默认值相同 | 同上，按后缀判断 |
| `app.trace.enabled` | 布尔，`true` | 生成并传递 traceId，写入日志、出站请求和响应头，见 [traceId](usage.md#traceid) |
| `app.context.enabled` | 布尔，`false` | 启用跨服务上下文传播；traceId 开启时已自动启用，见[功能与用法](usage.md#跨服务上下文传播) |
| `app.context.headers` | 列表，空 | 透传的请求头白名单 |
| `app.context.mdc` | 布尔，`false` | 将上下文写入 MDC |
| `app.context.async` | 布尔，`false` | 注册传递上下文的 TaskDecorator；已有业务 TaskDecorator 时退让 |
| `app.tag-routing.enabled` | 布尔，`false` | 启用 Feign 标签路由，依赖上下文传播：traceId 与 `app.context.enabled` 都关闭时启动失败；见[标签路由](integrations.md#标签路由) |
| `app.tag-routing.header` | 字符串，`X-Route-Tag` | 携带标签的请求头，链路上各服务需要一致 |
| `app.tag-routing.metadata-key` | 字符串，`tag` | 实例 metadata 中的标签键 |
| `app.internal-call.enabled` | 布尔，`true` | 默认 RestTemplate 与 Feign Client 的出站请求携带内部调用标记；访问外部系统的请求也会携带 |
| `app.internal-call.header` | 字符串，`X-Internal-Call` | 内部调用标记的请求头名称，调用方与服务端需要一致 |
| `app.event.pools.<名称>.threads` | 整数，`4` | 异步事件线程池的线程数，固定不伸缩；未配置 `default` 时默认池使用默认值 |
| `app.event.pools.<名称>.queue` | 整数，`1000` | 排队上限 |
| `app.event.pools.<名称>.overflow` | `discard` / `caller-runs`，`discard` | 队列满时丢弃并记录，或由发布事件的线程执行 |
| `app.event.shutdown-timeout` | Duration，`30s` | 应用关闭时等待已排队事件执行完的最长时间 |
| `app.stack-trace.simplify.enabled` | 布尔，`false` | 错误通知使用精简堆栈 |
| `app.stack-trace.simplify.include` | 前缀列表，空 | 始终保留的类名前缀 |
| `app.stack-trace.simplify.exclude` | 前缀列表，常见框架前缀 | 丢弃的类名前缀，配置后替换默认值 |
| `app.stack-trace.simplify.max-frames` | 整数，`0` | 每层异常最多输出帧数，0 不限制 |
| `app.notice.suppress-window` | Duration，`0` | 相同异常的通知抑制窗口，0 不抑制；对定时任务与 Web 通知都生效 |
| `app.error.notice.web` | 布尔，`false` | Web 兜底处理的未知异常发送错误通知 |
| `app.error.debug.enabled` | 布尔，`false` | 允许凭令牌在响应中返回异常详情 |
| `app.error.debug.header` | 字符串，`X-Debug-Token` | 携带令牌的请求头 |
| `app.error.debug.token` | 字符串，未配置 | 调试令牌，为空时调试详情不生效 |
| `app.redis.key-prefix` | 字符串，未配置 | `iminling-redis` 中 RedisTemplate / StringRedisTemplate 的 key 前缀 |
| `app.rocketmq.name-server` | 字符串，未配置 | `iminling-rocketmq` 的 NameServer 地址，多个用分号分隔；配置后模块才生效 |
| `app.rocketmq.namespace` | 字符串，未配置 | 命名空间，多个环境共用一套集群时用于隔离主题和消费组 |
| `app.rocketmq.producer.group` | 字符串，服务名 | 发送组；未配置服务名时必须设置，否则启动失败 |
| `app.rocketmq.producer.send-timeout` | Duration，`3s` | 发送超时 |
| `app.rocketmq.producer.retry-times` | 整数，`2` | 发送失败后的重试次数 |
| `app.rocketmq.consumer.enabled` | 布尔，`true` | 是否启动 `@MqListener` 消费者；单元测试等不连接 Broker 的场景可关闭，发送不受影响 |
| `app.rocketmq.consumer.threads` | 整数，`20` | 每个消费组的消费线程数 |
| `app.rocketmq.consumer.max-reconsume-times` | 整数，`16` | 消费失败的最大重试次数，超过后进入死信队列；广播消费不重试 |
| `app.script.location` | 字符串，未配置 | 脚本目录，支持 `classpath:` 前缀或本地路径，用于开发和测试；业务提供 `ArtifactSource` 或 `BindingSource` Bean 时不生效 |
| `app.script.class-cache-size` | 整数，`500` | 脚本编译结果缓存数量 |
| `app.script.binding-cache-size` | 整数，`10000` | 脚本绑定缓存数量，包含没有绑定的范围 |
| `app.script.secrets.<名称>` | 字符串，空 | 脚本密钥的默认来源；业务提供 `SecretProvider` Bean 时不生效 |
| `app.script.points.<扩展点>.timeout` / `max-concurrency` / `queue-capacity` | Duration / 整数 / 整数，沿用扩展点注解 | 覆盖扩展点的超时、线程数和队列长度，重启后生效；名称含点号时在 YAML 中写作 `"[api.customize]"` |
| `app.script.points.<扩展点>.max-share` | 小数，`0.5` | 声明了 `isolateBy` 的扩展点中，单个维度值可占用的线程比例，1 表示不限制 |
| `app.script.api.enabled` | 布尔，`false` | 启用对外接口按客户定制；需要脚本存储和 `ApiCustomerResolver` Bean，缺少时启动失败 |
| `app.script.api.app-key-param` / `app-key-header` | 字符串，`appKey` | 传递 appKey 的查询参数和请求头；同时出现且不一致时不执行脚本 |
| `app.script.api.max-body-size` | DataSize，`2MB` | 交给脚本处理的请求体上限，超过时返回 413；没有脚本的请求不受限 |
| `app.script.api.order` | 整数，`0` | 过滤器顺序，业务验签过滤器必须排在其后 |
| `app.script.api.notice` | 布尔，`false` | 接口脚本失败时发送错误通知 |
| `errorHandler.enable` | 布尔，`false` | 错误通知总开关，作用于定时任务与 Web 异常通知；关闭时仍记录错误日志 |
| `error.notice.user` | 逗号分隔字符串，未配置 | 通知接收人。当前直接用 Environment 转成 List，不按配置属性对象绑定；推荐使用字符串形式 |

### 基础配置示例

```yaml
filters:
  login: enable
  auth: enable

mybatis:
  sql:
    log: false

mybatis-plus:
  refresh-mapper: false
  refresh-mapper-interval: 5

app:
  customize:
    feign: true
```

MyBatis、Feign 相关键只有在对应可选依赖和自动配置生效时才起作用，添加键本身不会引入组件。

通知设置推荐使用 `.properties` 的直接属性形式：

```properties
errorHandler.enable=true
error.notice.user=ops-user-1,ops-user-2
```

`error.notice.user` 是业务 `SendNoticeService` 接收的目标标识，不固定代表 Telegram Chat ID。当前通知代码直接读取该属性，不能把 YAML 的 `user: [a, b]` 或索引数组绑定视为已经支持。

## 自动配置与 Bean 覆盖

注册入口为 web 模块的 [AutoConfiguration.imports](../iminling-web/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports) 、redis 模块的 [AutoConfiguration.imports](../iminling-redis/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports) 与 rocketmq 模块的 [AutoConfiguration.imports](../iminling-rocketmq/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports)。

| 自动配置 | 条件 | 注册内容与覆盖边界 |
| --- | --- | --- |
| `WebBeanAutoConfiguration` | Servlet Web 应用 | 校验切面、请求日志过滤器、异常与返回处理、JsonMapper、请求读取器、参数处理器、业务拦截器和 RestTemplate；主要 Bean 使用 `@ConditionalOnMissingBean` |
| `CustomizeMvcAutoConfiguration` | Servlet Web 应用 | 注册业务拦截器、消息转换、静态资源、内容协商和 `corsFilter`；这一组没有单独的布尔总开关 |
| `ContextAutoConfiguration` | `app.context.enabled=true` 或 traceId 开启（默认） | `ContextFilter`、`ContextPropagationInterceptor`、默认请求头透传实现，以及可选 TaskDecorator；Filter、Interceptor 支持业务 Bean 覆盖 |
| `InternalCallAutoConfiguration` | `app.internal-call.enabled` 未关闭 | 默认 RestTemplate 与 Feign Client 使用的 `InternalCallInterceptor`，支持业务 Bean 覆盖 |
| `AuditAutoConfiguration` | 始终注册 | `@Audit` 切面和默认的 `LogAuditRecorder`；存在业务 `AuditRecorder` Bean 时默认实现退让 |
| `CustomizeMybatisConfig` | MyBatis-Plus 自动配置与分页插件类存在 | 分页拦截器、填充处理器、批量写 SQL 注入器、Map 包装配置，以及受配置项控制的 SQL 日志、慢 SQL 和 mapper 热加载 |
| `CustomizeFeignAutoConfiguration` | Feign / LoadBalancer 类存在，且未关闭 `app.customize.feign` | 默认 Client、Decoder 和 Feign 接口的 MVC 排除；Client / Decoder 支持业务 Bean 覆盖 |
| `TraceAutoConfiguration` | `app.trace.enabled` 未关闭 | 生成与传递 traceId 的 `TracePropagator`；另有环境后处理器设置默认日志格式中的 traceId |
| `AsyncEventAutoConfiguration` | 始终注册 | `@AsyncEventListener` 的监听器工厂与线程池；存在 Micrometer 时上报线程池指标 |
| `TagRoutingAutoConfiguration` | Feign / LoadBalancer 类存在，且 `app.tag-routing.enabled=true` | 标签透传、Feign 请求拦截器，以及各服务实例列表的标签筛选 |
| `RedisTemplateAutoConfiguration`（redis 模块） | Spring Data Redis 存在 | JSON 值的 `redisTemplate`，配置前缀时还有带前缀的 `StringRedisTemplate`；均可由业务 Bean 覆盖 |
| `LockAutoConfiguration`（redis 模块） | Redisson 在类路径且存在 `RedissonClient` Bean | `LockClient`、`LockTemplate`、`LockFailureHandler` 与 `@DistributedLock` 切面；前三者可由业务 Bean 覆盖 |
| `RocketMqAutoConfiguration`（rocketmq 模块） | 配置了 `app.rocketmq.name-server` | 发送端 `DefaultMQProducer`、`MqSender`、`@MqListener` 消费容器；引入 `iminling-web` 时还有传递上下文的 `ContextMqInterceptor`。发送端、`MqSender` 和上下文拦截器可由业务 Bean 覆盖 |
| `ScriptSourceAutoConfiguration`（script 模块） | 配置了 `app.script.location`，且业务未提供存储 Bean | `FileScriptSource` |
| `ScriptAutoConfiguration`（script 模块） | 存在 `ArtifactSource` 和 `BindingSource` Bean | `ScriptRuntime` 及 JSON、HTTP、加解密、密钥的默认实现，均可由业务 Bean 覆盖；可选的上下文传递、编译失败通知和指标 |
| `ScriptApiAutoConfiguration`（script 模块） | Servlet Web 应用，引入 `iminling-web`，且 `app.script.api.enabled=true` | `ApiScriptFilter` |

web 模块对 JsonMapper、RestTemplate 等基础 Bean 的默认实现，可以通过业务提供同类型 Bean 覆盖。`GlobalArgumentBeanPostProcessor` 还会在已有 `GlobalArgumentResolverConfig` 时退让，避免这两种注册方式同时生效。

MyBatis 的 `MybatisPlusInterceptor` 和 `MetaObjectHandler` 支持同类型 Bean 覆盖。业务自己提供 `MybatisPlusInterceptor` 后，需要自行加入分页插件；本库不会再向业务拦截器补装它。Map 的 `ConfigurationCustomizer`、SQL 日志和热加载不能都按“同类型 Bean 自动退让”理解，详见[可选集成](integrations.md)。

### 定制 JsonMapper

```java
package example;

import com.iminling.common.json.JsonUtil;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
public class JsonConfiguration {
    @Bean
    public JsonMapper applicationJsonMapper() {
        return JsonMapper.builder()
                .configureForJackson2()
                .addModule(JsonUtil.conventions())
                .build();
    }
}
```

`JsonUtil.conventions()` 包含 Long 转字符串和日期格式规则。Jackson 3 通过 builder 构建 mapper，不能沿用 Jackson 2 的原地修改方式。

业务 JsonMapper Bean 会用于本库参数转换、MVC 常规对象消息转换和默认 RestTemplate。`JsonUtil.getInstant()` 仍是静态共享实例，直接调用 JsonUtil，以及部分字符串返回、授权响应和 Feign 解包路径，不会自动切换到业务 Bean。不要据此假定所有 JSON 路径都能由一个业务 Bean 完全接管。

## 默认 Web 行为

| 行为 | 当前实现 |
| --- | --- |
| 参数名 | 依赖消费项目的 `-parameters`；本库 POM 设置为 true，不会自动修改独立消费项目的编译参数 |
| JSON | Long 输出字符串；日期 `yyyy-MM-dd`、时间 `HH:mm:ss`、日期时间 `yyyy-MM-dd HH:mm:ss` |
| 内容协商 | 忽略 `Accept` 请求头，启用参数式协商，默认 JSON |
| CORS | 注册名为 `corsFilter` 的 Bean，允许任意 Origin、请求头和方法；未启用允许携带凭据 |
| 静态资源 | 添加 `/static/**` → `classpath:/static/` |
| 业务过滤器顺序 | 先登录过滤器，再权限过滤器；同组 Bean 由 Spring 排序，跨组不按 `getOrder()` 混排 |
| 排除路径 | 日志排除与业务拦截器排除分别配置，默认值均为 `/error`、`/do_not_delete/*`、`/fonts/**`、`/css/**`、`/actuator/**`、`/webjars/**` 及常见静态资源后缀 |

`corsFilter` 没有 `@ConditionalOnMissingBean`，因此不能简单再声明同名 Bean 并期望本库退让。若应用完全接管 MVC，可通过 Spring Boot 标准配置排除 `com.iminling.web.config.CustomizeMvcAutoConfiguration`，再自行注册所需的拦截器、消息转换与 CORS；排除这一配置会同时移除它承担的其他 MVC 设置。默认 JsonMapper、异常处理等仍由 `WebBeanAutoConfiguration` 提供。

## HTTP 默认值与超时规则

`OkHttpUtils.okHttpClientBuilder()` 的默认值：

| 参数 | 默认值 |
| --- | --- |
| 连接超时 | 5,000 毫秒 |
| 读取超时 | 10,000 毫秒 |
| 写入超时 | 10,000 毫秒 |
| 连接失败重试 | 开启；本库 Feign Client 显式关闭 |
| 连接池 | 最多 5 个空闲连接，保持 300 秒 |
| 日志 | 默认加入 `OkHttpLoggingInterceptor` |

### HTTP 超时规则

```yaml
app:
  http:
    timeout:
      enabled: true
      rules:
        - host: api.example.com
          path: /reports/**
          method: GET
          read: 30s
        - service: order-service
          path: /orders/export
          connect: 1s
          read: 60s
```

| 字段 | 说明 |
| --- | --- |
| `host` | 目标主机，不区分大小写；Feign 经过负载均衡后为实例地址，一般改用 `service` |
| `service` | Feign 客户端名称（`@FeignClient` 的 name）；声明了 service 的规则不会匹配 RestTemplate 请求 |
| `path` | Ant 风格路径，不区分大小写 |
| `method` | HTTP 方法，不区分大小写 |
| `connect` / `read` / `write` | Duration；未设置的项沿用客户端原值。`write` 只对 RestTemplate 生效 |

规则按声明顺序匹配，未设置的条件不参与匹配，取第一条命中的规则；未命中的请求保持原超时。RestTemplate 为命中的规则派生 OkHttp 客户端，与默认客户端共享连接池和拦截器；业务添加的 `ClientHttpRequestInterceptor` 对命中规则的请求同样生效。Feign 替换本次请求的 `Request.Options`，未命中时仍使用 `spring.cloud.openfeign.client.config` 等原有设置。规则在启动时绑定，运行期修改配置不会刷新。业务自行提供 RestTemplate 或 Feign Client Bean 时，本规则不作用于这些 Bean。

## 未实现的配置能力

- 本库没有内置“按注解自动完成登录、角色或权限判断”的实现，需要业务注册过滤器。
- 本库没有 JPA、QueryDSL、Swagger、OpenAPI 或 Nacos 专用自动配置。
