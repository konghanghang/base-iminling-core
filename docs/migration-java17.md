# 从 2.x 迁移到 3.x

[返回 README](../README.md) · [功能与用法](usage.md) · [配置参考](configuration.md) · [可选集成](integrations.md)

本指南面向引用旧版 `com.iminling` 公共库的项目。3.x 是新的兼容性基线，需要重新编译和接入验证，不保证与旧版二进制兼容。

## 1. 确认目标运行环境

| 项目 | 3.x 基线 |
| --- | --- |
| Java | 最低 17，编译目标 17 |
| Spring Boot / Spring Framework | 4.0.9 / 7.0.x |
| Spring Cloud | 使用 Feign 时配套 2025.1.4 |
| JSON | Jackson 3 |
| 本库版本 | `3.0.0-SNAPSHOT` |
| 构建 | Maven 3.9.11（通过 Wrapper），移除 Gradle |

Spring Boot 2 / Java 8 项目不能只替换公共库版本。先确定业务应用的框架升级范围，再替换依赖。需要维持旧运行环境时继续使用旧版库。

本仓库的 Kotlin 源码和测试已转为 Java，消费项目无需 Kotlin 编译配置；OkHttp 传递引入的 Kotlin 标准库仍存在，不等同于运行时依赖完全没有 Kotlin。

## 2. 本地安装并替换依赖

当前版本尚未发布到 Maven 仓库，先在本仓库构建并安装：

```sh
./mvnw clean verify
./mvnw install
```

在消费项目更新公共库版本，并启用方法参数名：

```xml
<properties>
    <java.version>17</java.version>
    <maven.compiler.release>17</maven.compiler.release>
    <maven.compiler.parameters>true</maven.compiler.parameters>
</properties>

<dependencies>
    <dependency>
        <groupId>com.iminling</groupId>
        <artifactId>iminling-web</artifactId>
        <version>3.0.0-SNAPSHOT</version>
    </dependency>
</dependencies>
```

2.x 的 `iminling-core` 在 3.x 中改名为 `iminling-web`，Maven 不会把它识别为 2.x 的新版本，需要手动替换依赖坐标。包名同步由 `com.iminling.core` 改为 `com.iminling.web`，业务代码中的 import 一并替换，例如 `com.iminling.core.annotation.EnableResolve` 改为 `com.iminling.web.annotation.EnableResolve`；自动配置类 `CoreBeanAutoConfiguration` 改名为 `WebBeanAutoConfiguration`，按类名排除自动配置的项目需同步修改。

仅使用工具类的项目可以引用 `iminling-common`。业务项目不需要改成与本库相同的构建工具，但应配置等价的 Java 版本和 `-parameters`。

自动配置入口已改用 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`，本库不再通过旧 spring.factories 注册这组自动配置。正常的 Spring Boot 应用不需要为此扫描 `com.iminling`。

## 3. 更新 Java 与 JSON API 调用

### Java 静态方法

旧版 Java 调用中的 `.Companion` 改为静态方法调用，例如 `AESUtils.Companion.encryptECB(...)` 改为 `AESUtils.encryptECB(...)`。AES 相关方法声明 GeneralSecurityException，需要在调用处捕获或透传；证书 HTTP 方法还可能声明 IOException。

过滤器接口的 getAnnotation 是 Java 默认方法，业务实现无需补写。可变模型仍通过 Java getter / setter 访问；不要把此次迁移理解为所有模型均已改成不可变 record。

### Jakarta 包名

| 旧 API | 新 API |
| --- | --- |
| `javax.servlet.*` | `jakarta.servlet.*` |
| `javax.validation.*` | `jakarta.validation.*` |

JDK 自带的 `javax.crypto`、`javax.net.ssl`、`javax.imageio` 保持原包名。`org.hibernate.validator.*` 属于仍在使用的校验实现，不是本库继续集成了 JPA / Hibernate ORM。

### Jackson 3

| 旧 API | 3.x 中的 API |
| --- | --- |
| `com.fasterxml.jackson.core.*` | `tools.jackson.core.*` |
| `com.fasterxml.jackson.databind.*` | `tools.jackson.databind.*` |
| `com.fasterxml.jackson.dataformat.*` | `tools.jackson.dataformat.*` |
| 通用 Jackson 注解 | 仍为 `com.fasterxml.jackson.annotation.*` |

Jackson 3 还更改了部分类型，例如 ValueSerializer、ValueDeserializer、SerializationContext；不要仅批量替换包名前缀。Java 时间支持已集成，不再照搬旧版的 jsr310 module 配置。

JsonUtil.getInstant() 现在返回 JsonMapper；JsonUtil 的 TypeReference 重载使用 Jackson 3 类型。定制 mapper 使用 builder，见[配置参考](configuration.md#定制-jsonmapper)。

保留的默认 JSON 协议包括 Long 转字符串和固定日期时间格式。迁移业务应用后，仍需检查自定义 JsonMapper、消息转换器、前端类型和 Feign 返回类型是否遵守同一约定。

### 错误码

`MessageCode` 改为实现 `ErrorCode` 接口，只保留通用码；`ResultModel`、`BizException`、`AuthorizeException` 改为接收 `ErrorCode`。

| 2.x | 3.x |
| --- | --- |
| `fail(MessageCode)` / `new BizException(MessageCode)` / `new AuthorizeException(MessageCode)` | 参数类型改为 `ErrorCode`，传入 `MessageCode` 常量的调用无需修改 |
| `getMessageCode()` / `setMessageCode()` | `getErrorCode()` / `setErrorCode()` |
| `INTERNET_ERROR_400` / `INTERNET_ERROR_405` / `INTERNET_ERROR_406` | `BAD_REQUEST` / `METHOD_NOT_ALLOWED` / `NOT_ACCEPTABLE` |
| `TOKEN_INVALID_CLAIM` | 已删除，可改用 `TOKEN_EXPIRED` 或业务自定义码 |
| `PARAM_CODE_ERROR`、`PARAM_IS_NULL`、`IMAGE_FORMAT_ERROR` | 已删除，由业务自定义 |
| `USER_*`、`ARTICLE_*`、`JOB_*`、`SYSTEM_*`、`TRANSACTION_ERROR`、`ERROR_MAX` | 已删除，由业务自定义 |

业务错误码的定义方式见[功能与用法](usage.md#错误码)。成功和默认失败的 code、message 保持不变。

## 4. 调整可选组件与已移除能力

### MyBatis-Plus 与 Feign

这些依赖是 optional，需由消费项目显式声明，完整片段见[可选集成](integrations.md)。

- MyBatis-Plus 使用 Boot 4 starter 和单独的 jsqlparser 模块，默认分页为 MySQL。
- Feign 使用 Spring Cloud LoadBalancer 替代 Ribbon，依赖 OpenFeign、LoadBalancer 和 feign-okhttp。
- 本库不再固定旧 Spring Cloud Alibaba BOM，也没有 Nacos 专用自动配置，业务按目标兼容版本接入服务发现。
- 自定义 Client、Decoder、MybatisPlusInterceptor 或 MetaObjectHandler 时，应检查默认 Bean 是否退让，以及业务实现是否保留所需能力。

### JPA / QueryDSL

本库已移除 JPA 自动配置、QueryDSL 依赖、JPageBuilder，以及相应测试和注册项。原先依赖本库提供 JPAQueryFactory 或分页构建的代码，需要在业务项目自行实现，或改用仍保留的 MyBatis-Plus 分页。

### Swagger / OpenAPI

本库已移除 Swagger/OpenAPI 依赖、UI、文档生成扩展、SwaggerDisplayEnum 注解和 Knife4jApiInfoProperties。旧的 `knife4j.info.*` 配置不再由本库读取，也不再提供文档端点。

需要 API 文档的业务项目自行引入兼容目标 Spring Boot 的文档组件和注解；原来自定义多参数 JSON、返回包装和枚举展示的文档扩展不会自动恢复。

本次删除作用于当前版本，没有改写 Git 历史或清除旧提交中的文件。

### Telegram 发送工具

本库已移除 `TelegramRobotApi`。它会把机器人令牌拼进请求地址并被 HTTP 日志打印，且不检查发送结果。需要 Telegram 通知时，在业务项目中实现 `SendNoticeService`，使用不记录请求地址的 HTTP 客户端，并检查返回结果。

## 5. 检查接入行为

按实际使用的能力验证：

- `@EnableResolve` 的策略、嵌套 JSON 参数名、空值及 Optional；消费项目已启用 `-parameters`。
- 统一返回的结构、Long 字符串、日期格式；ResponseEntity、流式响应和直接 ResultModel 的处理方式。
- HTTP 状态码与业务 code；参数校验、BizException 当前通常使用 HTTP 500。
- 业务 LoginFilter / AuthFilter 的注册、注解判断、组内顺序和请求上下文。日志排除与业务拦截器排除已分别配置，见[日志说明](usage.md#日志与路径排除)。
- web 模块默认 CORS、内容协商和消息转换设置与业务原有 MVC 配置是否一致，见[配置参考](configuration.md#默认-web-行为)。
- MyBatis 真实查询、分页、填充和现有 customizer；Feign 服务发现、返回解包、超时和业务失败码处理。

traceId 默认开启：日志格式中多出 `[traceId]`（未自定义 `logging.pattern.correlation` 时）；默认 RestTemplate、Feign Client 的所有出站请求（包括调用第三方）带上 `X-Trace-Id`，每个响应也带上该头；上下文传播的过滤器和出站拦截器因此默认启用，非 Web 应用也会注册。不需要时设置 `app.trace.enabled=false`。

日志默认值有变化：入站请求日志（`app.log.request.*`）的正文保留长度由 500 改为 2000 个字符，并默认对 `Authorization` 打码；出站请求日志（默认 RestTemplate 与 Feign Client）的请求体、响应体由完整输出改为保留 2000 个字符，并默认对 `Authorization` 打码，需要完整记录的调用用 `HttpLog.full` 包住。日志采集或检索依赖原有内容的，请先调整配置。

`filters.log` 常量已删除，请求日志改用 `app.log.request.*` 配置；`LogUtils` 已删除，`CustomizeGlobalFilter` 构造时需要传入 `RequestLogPolicy`；`RequestLog.wrap` / `ResponseLog.wrap` 增加 `RequestLogPolicy` 参数；`GlobalInterceptor` 的第三个构造参数由 `ConfigurableEnvironment` 改为排除路径 `PathMatcher`。`application.rest.timeout.enable` 与固定的 GET `/index` 超时规则已删除，`UrlProperties` 由 `app.http.timeout.rules` 取代；`EnhanceRestTemplate` 构造参数改为 OkHttpClient 与 `HttpTimeoutMatcher`，`CustomizeFeignClient` 增加 `HttpTimeoutMatcher` 参数；`GlobalSpringErrorHandler` 改为接收 `ErrorNotifier`；`GlobalExceptionHandler` 构造时需要 `ErrorNotifier`、`ErrorProperties` 和堆栈渲染函数。

## 验证入口

```sh
./mvnw clean verify
./mvnw install
./mvnw -f integration-tests/consumer/pom.xml clean verify
```

仓库测试覆盖 JSON/XML、AES、MVC 参数与返回、校验、鉴权失败、请求上下文清理、Feign 解包、本地 HTTP、H2 下的 MyBatis 查询和 mapper 重载。独立消费项目验证真实 JAR 的自动配置与 HTTP 行为，并断言 JPA、QueryDSL、Swagger/OpenAPI 不在类路径中。

本地验证使用本机 JDK 17，不要求安装其他 JDK。真实注册中心、生产数据库、远端服务和 Maven Central 发布凭据需在相应环境验证；GitHub 上的代码推送不代表 Maven 制品已经发布。
