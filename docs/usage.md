# 功能与用法

[返回 README](../README.md) · [配置参考](configuration.md) · [可选集成](integrations.md)

本页说明默认行为和接入方式。独立应用的完整启动示例见 [README](../README.md#快速接入)；MyBatis-Plus、Feign 的依赖和示例见[可选集成](integrations.md)。

## 自定义参数解析

### 策略与优先级

`@EnableResolve` 可放在 Controller 类或方法上。方法上的设置优先，即使值为 `NONE` 也不会回退到类级设置。

| 策略 | 自定义 JSON 参数 | 统一返回 |
| --- | --- | --- |
| `NONE` | 关闭 | 关闭 |
| `ARGUMENTS` | 开启 | 关闭 |
| `RETURN_VALUE`（注解默认值） | 关闭 | 开启 |
| `ALL` | 开启 | 开启 |

方法和类都没有注解时，不启用这两项处理；异常处理、请求日志和其他全局配置仍可生效。

### 请求结构

下面的参数示例不需要 `@RequestBody`：

```java
package example;

import com.iminling.web.annotation.EnableResolve;
import com.iminling.web.constant.ResolveStrategy;
import com.iminling.web.page.PageModel;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
public class SearchController {
    public record Condition(String name) {}

    @PostMapping("/items/{category}")
    @EnableResolve(ResolveStrategy.ALL)
    public Map<String, Object> search(
            Condition condition,
            PageModel pageModel,
            @PathVariable String category,
            @RequestHeader("X-Tenant") String tenant) {
        return Map.of("name", condition.name(), "page", pageModel.getPageNum(),
                "category", category, "tenant", tenant);
    }
}
```

```sh
curl -X POST http://localhost:8080/items/books \
  -H 'Content-Type: application/json' \
  -H 'X-Tenant: demo' \
  -d '{"condition":{"name":"Java"},"pageModel":{"pageNum":1,"pageSize":10}}'
```

参数处理规则：

- 支持 POST、PUT、PATCH；Content-Type 为 `application/json`、`text/plain`，或缺省。`text/plain` 的内容也必须是合法 JSON。
- 使用方法参数名查找顶层 JSON 属性，保留 `-parameters` 是必要条件。单个 DTO 也需要外层参数名，不能直接省略这一层。
- `@PathVariable`、`@RequestHeader`、ServletRequest / ServletResponse 参数交给 Spring；自定义处理器排在默认参数处理器之前，其他注解不能一概视为会跳过，例如不要将同一参数的 `@RequestParam` 当作 query 参数保留通道。
- 缺少字段或 JSON null 时，引用参数一般得到 null，`Optional<T>` 得到 `Optional.empty()`；只有空实例字段的 Bean 也可能被判断为空。
- 缺少 boolean 基本类型得到 false；缺少数值基本类型得到对应的 0；缺少 char 会报错。若要区分“未提供”和“0”，使用包装类型并结合约束。
- 空请求体不会自动创建 DTO；业务应处理 null，或在参数上添加 `@NotNull` 并启用校验。
- GET、表单和文件上传沿用 Spring 常规方式，不应套用这套 JSON 参数约定。需要常规 `@RequestBody` 的接口可用 `RETURN_VALUE` 仅包装返回值。

## 统一返回与异常

### 返回结构

成功的包装结果为 `ResultModel<T>`，默认成功码为 200，消息为“请求成功”：

```json
{"code":200,"data":{"name":"Alice"},"message":"请求成功"}
```

`ResultModel.ok()`、`fail()`、`fail(String)`、`fail(ErrorCode)`、`fail(String, int)` 可直接构造结果，数据通过 `setData()` 设置。无参 `new ResultModel<>()` 的 code 为 0；它不等同于 `ok()`。

### 错误码

`ErrorCode` 接口定义 `getCode()` 和 `getMessage()`。本库的 `MessageCode` 只提供通用码：`RESULT_OK`、`RESULT_FAIL`、`BAD_REQUEST`、`UNAUTHORIZED`、`FORBIDDEN`、`NOT_FOUND`、`METHOD_NOT_ALLOWED`、`NOT_ACCEPTABLE`、token 类、`PERMISSION_DENY` 和 `PARAM_ERROR`。业务错误码由业务自定义枚举实现 `ErrorCode`：

```java
package example;

import com.iminling.web.constant.ErrorCode;

public enum OrderError implements ErrorCode {
    STOCK_EMPTY(2001, "库存不足");

    private final int code;
    private final String message;

    OrderError(int code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public int getCode() { return code; }

    @Override
    public String getMessage() { return message; }
}
```

`throw new BizException(OrderError.STOCK_EMPTY)` 返回 HTTP 500 和 `{"code":2001,"message":"库存不足"}`。`AuthorizeException` 会把错误码的 code 设为 HTTP 状态，只应传入 4xx 范围的码。

下列声明返回类型不自动包装：`ResultModel`、`ResponseEntity`、`StreamingResponseBody`、`SseEmitter`。运行时已经是 `ResultModel` 的响应也避免再次包装。声明返回 String 且开启返回处理时，会输出统一结构的 JSON 文本，并设置 JSON Content-Type。

默认使用 JsonUtil 的格式约定：Long 为字符串，LocalDate / LocalTime / LocalDateTime 分别为 `yyyy-MM-dd` / `HH:mm:ss` / `yyyy-MM-dd HH:mm:ss`。JsonMapper 定制的覆盖边界见[配置参考](configuration.md#定制-jsonmapper)。

### HTTP 状态码与业务 code

HTTP 状态和 JSON 中的 `code` 是两层信息，不能假设永远相等：

| 场景 | 默认 HTTP 状态 | 返回体 |
| --- | --- | --- |
| 普通成功响应包装 | 沿用原响应状态，一般 200 | `code=200`、实际 data |
| Controller 直接返回 `ResultModel.fail(...)` | 未自行设置时一般仍为 200 | 失败 code / message |
| `AuthorizeException` | 取 ErrorCode 的 code，例如 401 / 403 | 对应 code / message |
| `BizException` | 500 | 有 ErrorCode 时使用它，否则为默认失败 code 500 和异常消息 |
| 参数绑定、缺少请求参数、Bean 校验异常 | 500 | `code=500`，message 为校验信息 |
| 找不到 Handler 或静态资源 | 404 | `code=404`，message 包含路径 |
| 其他 Exception | 500 | 默认系统异常，详细异常写入日志；可选发送错误通知或凭调试令牌返回详情，见[错误通知](#错误通知) |

这是当前实现的协议，不是把所有参数错误归为 HTTP 400。消费方应同时检查 HTTP 状态和返回体。

## 登录、权限和请求上下文

### 过滤器扩展

`@LoginRequired`、`@Authentication` 本身不会完成身份验证。实现 `LoginFilter` / `AuthFilter` 并注册为 Spring Bean，才能加入本库的业务拦截器。默认的 `DefaultLoginFilter`、`DefaultAuthFilter` 是空实现，也没有自动注册。

业务过滤器接收 HandlerMethod 和请求，可使用接口的 `getAnnotation()` 读取方法或类上的注解；它支持组合注解，`@Authentication` 上组合了 `@LoginRequired`。

一个需要业务补充 TokenVerifier Bean 的登录示例：

```java
package example;

import com.iminling.web.annotation.LoginRequired;
import com.iminling.web.config.filter.LoginFilter;
import com.iminling.web.constant.MessageCode;
import com.iminling.web.exception.AuthorizeException;
import com.iminling.web.util.ThreadContext;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;

@Component
public class DemoLoginFilter implements LoginFilter {
    public record Account(String id, Set<String> permissions) {}
    public interface TokenVerifier {
        Account verify(String authorization);
    }

    private final TokenVerifier verifier;

    public DemoLoginFilter(TokenVerifier verifier) {
        this.verifier = verifier;
    }

    @Override
    public int getOrder() { return 0; }

    @Override
    public void doFilter(HandlerMethod handler, HttpServletRequest request) {
        if (getAnnotation(handler, LoginRequired.class) == null) return;
        String authorization = request.getHeader("Authorization");
        if (authorization == null || authorization.isBlank()) {
            throw new AuthorizeException(MessageCode.TOKEN_NULL);
        }
        Account account = verifier.verify(authorization);
        if (account == null) throw new AuthorizeException(MessageCode.TOKEN_ERROR);
        ThreadContext.setAccount(account);
    }
}
```

权限过滤器同样由业务实现，下面示例只演示 permissions 全部匹配；roles 数组的具体语义由业务定义，并非库内已经实现：

```java
package example;

import com.iminling.web.annotation.Authentication;
import com.iminling.web.config.filter.AuthFilter;
import com.iminling.web.exception.AuthorizeException;
import com.iminling.web.util.ThreadContext;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Arrays;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;

@Component
public class DemoAuthFilter implements AuthFilter {
    @Override
    public int getOrder() { return 0; }

    @Override
    public void doFilter(HandlerMethod handler, HttpServletRequest request) {
        Authentication rule = getAnnotation(handler, Authentication.class);
        if (rule == null) return;
        DemoLoginFilter.Account account = ThreadContext.getAccount(DemoLoginFilter.Account.class);
        if (account == null || !account.permissions().containsAll(Arrays.asList(rule.permissions()))) {
            throw new AuthorizeException();
        }
    }
}
```

Controller 方法可标记 `@Authentication(roles = {}, permissions = {"item:read"})`，或只标记 `@LoginRequired`。实际业务应给上述 Account 集合定义非空约定，并实现 TokenVerifier Bean。

先执行所有登录过滤器，再执行所有权限过滤器；同组的 `getOrder()` 影响 Spring 注入顺序，不跨组重新排序。`filters.login=disable` / `filters.auth=disable` 可分别关闭一组过滤器；配置值必须是字符串 enable / disable，见[配置表](configuration.md#本库读取的配置项)。

业务过滤器对符合条件的 Controller 请求执行，并不由库自动按注解筛选；应像示例那样在业务实现里判断注解。`app.web.interceptor.exclude-paths` 中的路径会跳过本库的 MVC 拦截器，因此也跳过业务鉴权，见[日志与路径排除](#日志与路径排除)。

### ThreadContext

默认 Servlet 过滤器为当前线程设置 ClientInfo：Authorization 头原值、请求 IP 和请求开始时间；业务可以用 `setAccount()` / `getAccount(Class)` 保存用户，或用 `setAttribute()` / `getAttribute()` 保存属性。

请求过滤器在 finally 中清理上下文，MVC 拦截器在完成时也清理。它使用普通 ThreadLocal，不自动传播到线程池、`@Async` 或其他异步任务；这些任务应显式接收所需数据。脱离 HTTP 请求直接调用这些方法时，应由调用方在 finally 中 `clear()`。

### 跨服务上下文传播

需要在服务间透传租户、请求 ID 等字符串信息时，开启上下文传播：

```yaml
app:
  context:
    enabled: true
    headers: [X-Request-Id, X-Tenant]
    mdc: true
    async: true
```

- 入站：`ContextFilter` 读取 `headers` 中的请求头写入 `ContextHolder`，请求结束后清理；开启 `mdc` 时同时以请求头名为键写入 MDC。
- 出站：默认 RestTemplate 和本库 Feign Client 共用的 OkHttp 客户端会带上这些请求头；调用方已显式设置的同名头不覆盖。业务自行提供的 RestTemplate、Feign Client 或 OkHttpClient 需自行加入 `ContextPropagationInterceptor` Bean。
- 业务代码可以用 `ContextHolder.get()` / `put()` 读写上下文；只有 `headers` 中声明的键会被默认实现透传。
- 跨线程：`ContextSnapshot.capture().wrap(task)` 包装 Runnable / Callable；开启 `async` 且没有业务 TaskDecorator 时，本库注册的 TaskDecorator 会作用于 Spring Boot 自动配置的异步执行器。
- 扩展：实现 `ContextPropagator` 并注册为 Bean，可自定义请求头与上下文的转换，例如编码或改名。
- 出站透传不区分目标主机，调用第三方接口时同样会带上这些请求头；不希望外发的信息不要放进 `headers`，或为外部调用使用不带该拦截器的客户端。
- 含控制字符或非 ASCII 字符的值不会写入出站请求头。
- `mdc` 写入的各个请求头只在请求线程中设置，请求结束后恢复为进入前的值；TaskDecorator 只传递 `ContextHolder`。traceId 例外，见下文。

入站请求头不做校验，必须由网关剥离外部请求中伪造的同名头。`ContextHolder` 与 `ThreadContext` 相互独立，`ThreadContext` 的行为不变。

traceId 默认开启时，上下文传播的过滤器和出站拦截器已自动启用，`app.context.enabled` 只需在关闭 traceId 后仍要透传其他请求头时设置。

### traceId

默认开启，用于在日志里串起一次请求经过的所有服务和线程。不上报到链路追踪系统。

- **生成**：入站请求优先使用 `X-Trace-Id` 请求头；没有或格式不合法时，取 W3C `traceparent` 中的 trace-id；都没有就生成 32 位十六进制的新值。合法值只能包含字母、数字、`.`、`_`、`-`，最长 64 个字符，避免外部传入的值污染日志。
- **传递**：默认 RestTemplate、Feign Client 的出站请求带上 `X-Trace-Id`；[RocketMQ](integrations.md#rocketmq) 随消息属性传递；[异步事件](#异步事件)、`ContextSnapshot` 包装的任务和开启 `app.context.async` 后的 `@Async` 任务都会继承。
- **日志**：traceId 写入 MDC 的 `traceId`，所有恢复上下文的地方都会同步写入，执行结束后清理。没有配置 `logging.pattern.correlation` 时，本库将其设为 `[%X{traceId:-}] `，Spring Boot 默认日志格式会输出它；自己写了 `logback.xml` 的项目，在格式中加入 `%X{traceId}`。
- **响应**：每个响应带上 `X-Trace-Id`，调用方或客户反馈问题时提供这个值即可查询日志。
- **没有上游的入口**：没带 traceId 的消息在消费时生成新的；使用本库提供的定时任务调度器时，每次执行定时任务生成新的。业务自己定义了 `TaskScheduler` 时，可用 `scheduler.setTaskDecorator(TraceIds::withNewTrace)` 接入。
- **关闭**：`app.trace.enabled=false`。

出站请求不区分目标，调用第三方接口时也会带上 `X-Trace-Id`。

## 审计日志

在 Controller 或最外层 Service 方法上标注 `@Audit`，方法结束后记录一条审计日志：

```java
@Audit(module = "用户", action = "修改", target = "#req.id", fields = {"#req.name"})
public void update(UserReq req) {
    AuditDetails.put("before", userMapper.selectById(req.getId()).getName());
    // ...
}
```

- `target` 和 `fields` 是 SpEL，可用 `#参数名` 和 `#result`（返回值），在方法结束后取值。未列出的参数不会记录，不要列出密码等敏感字段。
- `AuditDetails.put()` 用于在方法内补充字段，例如修改前的值。
- 每条记录还包含模块、操作、操作人、IP、请求地址和方法、是否成功、失败原因、开始时间和耗时。请求地址不含查询参数；非 HTTP 调用时 IP、请求地址和方法为 null。
- 操作人需要业务提供，未提供时为 null：

```java
@Bean
AuditOperatorProvider auditOperatorProvider() {
    return () -> {
        Account account = ThreadContext.getAccount(Account.class);
        return account == null ? null : new AuditOperator(account.id(), account.name());
    };
}
```

默认以 JSON 输出到日志 `com.iminling.web.audit.LogAuditRecorder`。需要入库或发消息时注册 `AuditRecorder` Bean，可以有多个；注册后默认日志输出不再生效，仍需要时自行声明 `LogAuditRecorder` Bean。记录器在业务线程中同步执行，抛出的异常只写错误日志。

使用限制：

- 登录或权限被拦截、参数绑定失败的请求没有进入方法，不会记录。
- 同类内部调用不经过代理，不会记录。
- 方法处于外层事务中时，记录发生在外层事务提交之前，写库的记录器也会加入该事务，因此应标注在最外层方法上。
- 返回 `CompletableFuture`、`DeferredResult` 等异步结果的方法，在方法返回时就记录，不反映异步任务的最终结果；`@Async` 方法取不到请求线程中的操作人和 IP。
- IP 优先取自 `X-Forwarded-For` 等请求头，需要由网关覆盖外部传入的值，否则可以伪造。

## 异步事件

在指定线程池中异步处理 Spring 事件。发布仍用 `ApplicationEventPublisher`，同步监听直接用 Spring 原生的 `@EventListener`。

```java
@AsyncEventListener                    // 默认线程池
public void onOrderPaid(OrderPaid event) { ... }

@AsyncEventListener(pool = "notify")   // 独立线程池
public void sendSms(OrderPaid event) { ... }
```

```yaml
app:
  event:
    pools:
      default: { threads: 4, queue: 1000 }                          # 不配置时使用这组默认值
      notify:  { threads: 2, queue: 200, overflow: caller-runs }
```

- **隔离**：每个线程池的线程数固定、队列有界。会调用远程接口、执行慢 SQL 的监听器应放进独立的池，慢了只拖住自己，不影响默认池里的其他事件。引用未配置的池时启动失败。
- **队列满时**：默认丢弃事件，记录错误日志并累计拒绝次数；配置 `overflow: caller-runs` 后改由发布事件的线程直接执行，不丢事件，但发布方会变慢，监听器很慢时可能拖垮请求线程。
- **上下文**：执行前恢复发布方 `ContextHolder` 中的上下文，执行完清理。`ThreadContext` 中的用户、IP 等不会传递，需要时放进事件对象。
- **失败**：监听器抛出的异常只记录错误日志，日志不包含事件内容，不影响发布方和其他监听器。
- **条件**：`condition` 的 SpEL 在线程池中求值。
- **关闭**：应用关闭时先停止接收新事件，在 `app.event.shutdown-timeout`（默认 30 秒）内等待已排队的事件执行完，超时后放弃剩余事件并记录数量。
- **指标**：存在 Micrometer 时上报 `app.event.pool.active`、`app.event.pool.queued`、`app.event.pool.rejected`，按 `pool` 标签区分。

使用限制：

- **不等事务提交**：事件发布后立即提交执行。在事务中发布时，监听器可能在提交前执行，读不到刚写入的数据，事务回滚后也照样执行。依赖提交结果的事件，应在事务提交后再发布。
- **内存中的事件会丢**：队列满、应用重启或进程崩溃时，未执行的事件会丢失。不能丢的事件应使用 [RocketMQ](integrations.md#rocketmq)。
- **不要在循环里逐条发布**：批量处理时逐条发布会瞬间塞满队列，应合并成一个事件。


将 `@Validate` 放在由 Spring 管理的 Controller 方法上，配合 `jakarta.validation` 注解使用。切面会先校验方法参数本身的约束，再对非 null 参数对象执行 Bean 校验。嵌套对象需要 Jakarta `@Valid` 才会级联。

```java
package example;

import com.iminling.web.annotation.EnableResolve;
import com.iminling.web.annotation.Validate;
import com.iminling.web.constant.ResolveStrategy;
import com.iminling.web.validation.group.Create;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.*;

@RestController
public class ValidationController {
    public record CreateInput(@NotBlank(groups = Create.class) String name) {}

    @PostMapping("/validated-items")
    @EnableResolve(ResolveStrategy.ALL)
    @Validate(Create.class)
    public String create(@NotNull CreateInput input) {
        return input.name();
    }
}
```

- 参数对象约束使用 `@Validate` 指定的分组；未指定时是默认分组。本库提供 Create、Update 两个标记，也可自定义继承 ValidateType 的分组。
- 方法参数本身的约束由 executable validation 按默认分组处理；`@Validate(Create.class)` 不会把这一阶段同步切换为 Create 组。
- 切面匹配的是方法上的注解，虽然注解声明允许 TYPE / FIELD，也不能把类或字段上的单独标记视为会启动同一切面。
- 这是额外的校验入口，不等同于 Spring `@Valid` / `@Validated` 的全部行为；避免在同一接口上重复配置多套方法校验。
- `@DateTimeValid(format = "yyyy-MM-dd")` 用于字符串日期初筛，null 直接通过，非空约束需另加；当前使用长度判断和 SimpleDateFormat 默认宽松解析，不保证严格的日历日期校验。

## 日志与路径排除

### Servlet 请求日志

`CustomizeGlobalFilter` 默认输出 INFO 日志，包含 URI、方法、请求头、查询参数，以及请求后的状态、耗时、缓存的请求/响应正文和异常消息。`ResponseLog` 中两类正文各保留前 `app.log.request.max-body-length`（默认 2000）个字符；请求正文缓存还受过滤器构造的容量限制，并非一定完整。

默认仅 GET、POST、PUT、DELETE 且未被排除的路径启用这套正文缓存与日志，可通过 `app.log.request.methods` 调整。

路径排除包括 `/error`、`/do_not_delete/*`、`/fonts/**`、`/css/**`、`/actuator/**`、`/webjars/**`，以及 `.js`、`.gif`、`.jpg`、`.jpeg`、`.ico`、`.css`、`.ttd`、`.png` 后缀。Ant 路径匹配不区分大小写，后缀判断是直接 `endsWith`。

日志排除只影响日志。GlobalInterceptor 使用独立的 `app.web.interceptor.exclude-paths` / `exclude-suffixes`，默认值与日志排除相同；列入其中的路径不会经过本库参数预读及登录/权限过滤器。

`ignore-headers` 只决定不输出哪些头；需要脱敏的头配置到 `mask-headers`，默认为 `Authorization`。配置后替换默认值，例如：

```yaml
app:
  log:
    request:
      mask-headers: [Authorization, X-Token]
      max-body-length: 1000
```

请求体和响应体不做脱敏，含敏感字段的接口应加入排除路径或关闭请求日志。完整配置项见[配置参考](configuration.md#本库读取的配置项)。

### OkHttp 日志

`OkHttpUtils` 默认加入的拦截器使用 `OKHTTP_0` / `OKHTTP_1` 记录出站请求、响应、耗时和错误，默认 RestTemplate 与 Feign Client 都使用它。

- **截断**：请求体和响应体各保留前 2000 个字符，超出部分以 `...(truncated)` 标注。截断时只预读所需的响应字节，不影响调用方读取完整响应。
- **打码**：`Authorization` 头以 `******` 输出。
- **配置**：默认 RestTemplate 与 Feign Client 通过 `app.log.http.*` 调整长度、打码的头，或关闭这类日志；自建的 OkHttpClient 可调用拦截器的 `setMaxBodyLength()`、`setMaskHeaders()`、`setIgnoreHeaders()`。

需要完整记录某次调用时（例如向客户发送回调，事后要提供原始请求和响应），用 `HttpLog.full` 包住这次调用：

```java
ResponseEntity<String> response =
        HttpLog.full(() -> restTemplate.postForEntity(callbackUrl, body, String.class));
```

只有包在里面、在当前线程发起的同步调用完整记录，其他调用不受影响。OkHttp 的异步调用（`enqueue`）在其他线程执行，不受这个作用域控制。

日志只用于排查，会随日志滚动删除。需要长期留证的回调记录，应由业务另行存储。请求地址中的查询参数不做脱敏，令牌等凭据不要放在地址里。

## 常用工具

### JSON / XML

`JsonUtil.str2Obj()` 支持 Class、Type 和 Jackson 3 TypeReference；`convert()` 支持对象转换；`xml2Obj()`、`Obj2xml()`、`map2xml()` 处理 XML。直接使用 Jackson API 时，core/databind/dataformat 包名为 `tools.jackson.*`，通用注解保留 `com.fasterxml.jackson.annotation.*`。

`obj2Str("text")` 直接返回 `text`，不是包含引号的 JSON 字符串；某些空 Bean 会被它判为空。需要明确的 JSON 编码或异常传播时，直接使用 `JsonUtil.getInstant().writeValueAsString(value)`。`str2Obj` 解析失败通常记录日志并返回 null，不要把 null 自动解释成成功结果。

### HTTP

```java
package example;

import com.iminling.common.http.OkHttpUtils;
import java.io.IOException;
import okhttp3.Request;
import okhttp3.Response;

public final class HttpExample {
    public static String get(String url) throws IOException {
        var client = OkHttpUtils.okHttpClientBuilder().build();
        try (Response response = client.newCall(new Request.Builder().url(url).build()).execute()) {
            return response.body() == null ? "" : response.body().string();
        }
    }
}
```

业务应复用客户端，上例把创建过程放在方法内仅便于展示。证书重载 `okHttpSSLClientBuilder()` 支持文件路径或 InputStream：路径重载自动关闭文件流，InputStream 重载的生命周期由调用方管理。默认超时和按规则覆盖见[配置参考](configuration.md#http-默认值与超时规则)。

web 模块的默认 RestTemplate 使用 OkHttp 请求工厂、UTF-8 String 转换器、JSON 和 text/plain JSON 转换器。HTTP 错误会被 `RestTemplateErrorHandler` 转成 RuntimeException，消息为解码后并 trim 的响应正文，而非默认的 HttpClientErrorException / HttpServerErrorException。

### 加解密与 ID

AESUtils 提供 ECB / CBC，RSAUtils 提供签名、验签和加解密，MD5Utils / SHAUtils 提供摘要相关操作。参数格式和算法选择按各方法签名使用；Base64 编码、Hashids 和加密是不同用途。

```java
package example;

import com.iminling.common.crypto.AESUtils;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

public final class CryptoExample {
    public static String roundTrip(String text) throws GeneralSecurityException {
        byte[] key = Base64.getDecoder().decode(AESUtils.generateECBKey());
        byte[] iv = new byte[16];
        new SecureRandom().nextBytes(iv);
        String encrypted = AESUtils.encryptCBC(text.getBytes(StandardCharsets.UTF_8), key, iv);
        return AESUtils.decryptCBC(Base64.getDecoder().decode(encrypted), key, iv);
    }
}
```

CBC 的 String 参数重载要求 data、key、iv 都是 Base64 编码；byte[] 重载直接接收原始字节。示例为本地往返演示，跨请求使用时需要按业务协议保存/传输 IV 并管理密钥；不要使用仓库中的默认密钥常量作为业务密钥。

`IdUtils.encodeId()` / `decodeId()` 使用 Hashids 做数值 ID 编码；decode 失败或得到 0 时返回 null。Hashids 不是权限控制或密码学加密，不应据此决定用户是否能访问某个对象。

### 缓存和其他工具

`AbstractLocalCache<K,V>` 是 Caffeine 异步加载缓存，业务通过继承并实现 `loadData(K)` 提供数据；`getCache()` 可访问原生缓存接口。默认容量 1,000，访问后过期 300 秒，写后刷新 60 秒。构造器的两个时间参数都以秒为单位，刷新在 Caffeine 的访问/加载规则下触发，并非独立定时全量刷新。

每个实例创建独立单线程执行器，当前没有统一销毁接口，应复用实例。`DefaultLocalCacheImpl` 的加载逻辑只是 key 加时间戳；`CacheUtils` 已弃用，不作为新业务接入示例。

日期、文件、图片/验证码、Map、数值工具的具体签名以源码和 Javadoc 为准，避免复制一份容易失真的完整方法列表。

## 错误通知

使用 Spring 的 `@EnableScheduling`，且没有业务 TaskScheduler Bean 时，本库会提供带 GlobalSpringErrorHandler 的 ThreadPoolTaskScheduler。已有 TaskScheduler 时，本库退让，不会把错误处理器自动安装到业务调度器上。

通知需要同时满足：`errorHandler.enable=true`、配置接收人，并且存在业务实现的 SendNoticeService Bean。错误首先记录日志，再逐个调用服务与接收人。定时任务与 Web 异常共用同一个 `ErrorNotifier` Bean，业务可以注入它发送自己的异常通知（`notify`）或文本通知（`notifyMessage`，需传入用于判定重复的 key），也可以提供同类型 Bean 替换。

```java
package example;

import com.iminling.web.notice.SendNoticeService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class NoticeService implements SendNoticeService {
    private static final Logger LOG = LoggerFactory.getLogger(NoticeService.class);

    @Override
    public void sendNotice(String chatId, String content) {
        // 示例仅记录日志；业务可在这里连接自己的通知渠道。
        LOG.error("Scheduled task notice, recipient={}, detail={}", chatId, content);
    }
}
```

接收人配置形式见[配置参考](configuration.md#基础配置示例)。本库不内置具体通知渠道；接入 Telegram、钉钉、邮件等时，由业务实现 SendNoticeService。实现时注意不要把机器人令牌等凭据写进请求地址后被 HTTP 日志打印，并检查接口返回结果，避免发送失败无人知晓。

### Web 未处理异常

`app.error.notice.web=true` 时，兜底处理的未知异常也会发送通知，正文首行为请求方法和路径。通知失败只记录 WARN 日志，不影响响应。BizException、鉴权、参数校验等已处理异常不发送通知。

### 抑制重复通知

`app.notice.suppress-window` 大于 0 时，同一异常类型且首帧相同的异常在窗口内只通知一次；窗口过后的下一次通知末尾附带上个窗口被抑制的次数。抑制状态保存在本机内存，多实例各自计数。默认 0，不抑制。

```yaml
app:
  notice:
    suppress-window: 10m
  error:
    notice:
      web: true
```

### 调试详情

排查问题时，可以让携带正确令牌的请求直接返回异常详情：

```yaml
app:
  error:
    debug:
      enabled: true
      header: X-Debug-Token
      token: ${DEBUG_TOKEN}
```

请求头与令牌一致时，兜底异常响应的 `message` 为异常类型和消息，`data` 为堆栈文本（受精简堆栈配置影响）；HTTP 状态和 `code` 仍为 500。令牌为空时该功能不生效。令牌应通过环境变量或密钥管理注入，生产环境不建议长期开启。开启后，请求日志会自动以掩码输出该请求头。

### 精简堆栈

通知默认包含完整堆栈。开启精简后，每层异常保留首帧、`include` 前缀的帧及未命中 `exclude` 的帧，其余帧以计数代替：

```yaml
app:
  stack-trace:
    simplify:
      enabled: true
      include: [com.example.]
      max-frames: 30
```

`exclude` 默认包含 JDK 反射、Servlet 容器、Spring、MyBatis、Feign、OkHttp 等前缀，配置后整体替换默认值。工具类 `StackTraceFilter` 也可以直接调用。

日志输出不受该配置影响。需要在日志中精简堆栈时，在业务 `logback-spring.xml` 中注册转换器，参数为始终保留的前缀：

```xml
<conversionRule conversionWord="simpleEx"
                class="com.iminling.web.log.SimplifiedThrowableConverter"/>
<property name="CONSOLE_LOG_PATTERN"
          value="%d{HH:mm:ss.SSS} %-5level %logger{36} - %msg%n%simpleEx{com.example.}"/>
```
