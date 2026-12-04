# 脚本能力方案

[返回 README](../../README.md) · [配置参考](../configuration.md) · [可选集成](../integrations.md)

为 Java 服务提供可在运行时按租户、业务维度热更新的 Groovy 脚本能力。宿主服务通过类型化扩展点调用脚本，平台负责编译、缓存、隔离、超时、失败处理与刷新；脚本存储由使用方通过 SPI 接入。接入方式见[可选集成](../integrations.md#groovy-脚本引擎)。

## 适用范围

| 场景 | 方案 |
| --- | --- |
| 逻辑复杂、需调用 HTTP / 加解密的客户定制逻辑 | 使用本能力 |
| 字段 + 操作符 + 值的简单条件 | Java 内置实现加配置；确需运行时编辑时使用表达式引擎，不使用本能力 |
| 由外部人员编写的不可信代码 | 不适用；编译期白名单不是安全边界，需进程或容器级隔离 |

## 技术基线

| 项目 | 选择 |
| --- | --- |
| 脚本语言 | Groovy 4.0.x（`org.apache.groovy`） |
| 编译目标 | Java 17，与仓库其他模块一致 |
| Spring 集成 | Spring Boot 4 |

同一 JVM 只能存在一个 Groovy 版本。Spring Boot 4 管理的版本是 Groovy 5，本仓库在根 POM 覆盖为 4.0.x；这一设置不会传递给使用方，使用方需要自行覆盖。引擎启动时检查版本，不是 4.x 时直接失败。

JDK 8 与 Boot 2 暂不支持。为保留后续适配空间，engine 不依赖 Spring、Jackson 和 `iminling-common`，`api` 与 `spi` 包的公开类型不使用 record。后续适配需要替换内部的 Java 17 语法与 API、将 Caffeine 3 换为 2.9，并新增 Boot 2 自动配置模块。

## 模块划分

| 模块 | 职责 | 约束 |
| --- | --- | --- |
| `iminling-script-engine` | 扩展点机制、脚本 API、编译规则、Class 缓存、执行器、绑定解析、存储 SPI 及 classpath / 本地目录实现 | 只依赖 Groovy、Caffeine 和 slf4j |
| `iminling-script` | Boot 4 自动配置与配置属性；基于 `iminling-common` 实现 HTTP、JSON、加解密能力；`iminling-web` 为可选依赖，存在时用 `ContextSnapshot` 传递上下文、用 `ErrorNotifier` 发送编译失败通知；Micrometer 为可选依赖 | 仅做装配，不承载执行逻辑 |

不纳入本仓库：各业务的扩展点接口与 DTO（由业务仓库维护）、脚本中心服务、脚本测试工具与构建插件。

### engine 包结构

```
com.iminling.script
  ├─ api        ScriptContext、@ExtensionPoint、FailurePolicy、Scope、能力接口
  ├─ engine     ScriptRuntime、编译规则、Class 缓存、执行器、绑定解析
  └─ spi        ArtifactSource、BindingSource、宿主能力接口及 classpath / 本地目录实现
```

依赖边界由 ArchUnit 测试保证。

## 核心模型

| 概念 | 说明 |
| --- | --- |
| 扩展点 | 宿主声明的 Java 接口，标注 `@ExtensionPoint`，声明名称、超时、失败策略、scope 回退链、允许的能力与沙箱放宽项 |
| 制品 | 脚本源码加名称、版本、sha256；发布后不可修改 |
| 绑定 | scope（companyId / businessType / taskId / bizKey 等）到制品版本的映射，携带参数 JSON 与密钥引用名 |

```java
@ExtensionPoint(
    name = "callback.hangup.transform",
    timeout = "2s",
    failure = FailurePolicy.FAIL,
    scopes = {"task", "businessType", "company"},
    capabilities = {Capability.HTTP, Capability.SECRETS})
public interface HangupTransformer {
    HttpRequestSpec transform(HangupEvent event);
}
```

宿主调用：

```java
runtime.get(HangupTransformer.class, scope).transform(event);
```

脚本通过构造方法接收 `ScriptContext`，接口只声明业务参数，宿主的默认实现不需要处理上下文。

返回的代理负责绑定解析、超时、失败策略和指标；未命中绑定时使用宿主注册的默认实现。

### 绑定查找

`scopes` 从最具体到最宽泛声明，查找时依次去掉最前面的维度。`{"task", "businessType", "company"}` 的查找顺序为：

1. task + businessType + company
2. businessType + company
3. company

调用时缺少某个维度的值，则跳过包含该维度的层级。最具体的绑定加载失败时按失败策略处理，不回退到更宽泛的绑定。

### 失败策略

| 策略 | 行为 |
| --- | --- |
| `FAIL` | 抛出异常，由宿主处理 |
| `USE_DEFAULT` | 调用宿主注册的默认实现 |
| `SKIP` | 返回空结果：集合、Map、Optional 为空对象，基本类型为零值，其余为 null |

刷新到的新版本不可用时继续使用上一个可用版本并发送通知；无可用版本时按失败策略处理。

## 运行时

| 组件 | 说明 |
| --- | --- |
| 编译 | 每个扩展点一份编译配置（见[沙箱](#沙箱)）；编译失败同样缓存，不会每次调用重复编译 |
| Class 缓存 | 以扩展点和 sha256 为 key，每个制品独立 `GroovyClassLoader`；容量有上限，淘汰后由 GC 卸载 |
| 实例 | 每次调用新建实例 |
| 执行 | 每个扩展点独立的有界线程池；超时包含排队时间，通过 `Future.get(timeout)`、`cancel(true)` 与编译期注入的 `ThreadInterrupt` 中断脚本；线程与队列占满时按失败策略处理；提交任务时传递 MDC 与上下文 |
| 加载 | 首次调用在调用线程上读取并编译，不计入扩展点超时；`BindingSource.scopes` 可列出已有绑定时，启动阶段预编译 |
| 刷新 | 绑定及“没有绑定”的结果会缓存，使用方在收到变更事件或定时检查时调用 `ScriptRuntime.refresh(...)`；绑定未变化时不读取制品也不编译 |
| 指标 | `script.invocation` 按扩展点、制品、版本、结果统计次数与耗时 |

Groovy 用软引用缓存类信息，应用需要设置 `-XX:MaxMetaspaceSize`，否则旧版本的类要到堆内存紧张时才会回收。

## 存储 SPI

| SPI | 职责 |
| --- | --- |
| `ArtifactSource` | 按名称和版本获取制品 |
| `BindingSource` | 按扩展点和 scope 获取绑定 |

库内只提供 classpath / 本地目录实现，用于开发、测试与示例。数据库、Nacos、脚本中心等由使用方实现。

## 脚本能力

脚本仅能通过 `ScriptContext` 使用平台能力，不得访问数据库、Spring 容器、文件或自建线程。

| 能力 | 说明 |
| --- | --- |
| `http()` | 时长受扩展点剩余时间限制；默认不重试，脚本可对可重复执行的接口显式设置；仅允许访问绑定声明的主机，不跟随重定向，不能设置 `Host` 请求头；日志不含查询参数、请求头和正文 |
| `crypto()` | AES、HMAC、RSA 及常用签名方式 |
| `secret(name)` | 仅可读取绑定声明的密钥名，真实值由使用方提供 |
| `params(Class)` | 绑定参数反序列化为类型化对象 |
| `cache()` | 按绑定隔离、带 TTL 的 KV，用于缓存第三方 token 等 |
| `json()` / `clock()` / `log()` | JSON、可注入时钟、带脱敏的日志 |

宿主确需向脚本提供数据时，将窄接口作为扩展点方法的参数传入；参数类型自动加入该扩展点的白名单。

## 沙箱

默认 `STRICT`，分三层检查：

| 阶段 | 检查内容 |
| --- | --- |
| 类型解析前 | import 白名单；只允许 `@Override` 等标准注解，避免 `@Grab`、`@ASTTest` 等在编译期下载依赖或执行代码 |
| 类型解析后 | 源码中直接出现的类型（含字段、参数和泛型，避免经 JSON 得到 `File`、`Class` 等对象）、反射类方法名、方法指针、`static` 可变字段 |
| 静态编译后 | 按最终选中方法的声明类检查，覆盖推导类型和 Groovy 扩展方法（如 `'cmd'.execute()`）；再检查字节码，拒绝 `obj[name]` 形式的反射读取 |

`SecureASTCustomizer` 在类型推导前执行，拦不住 `'cmd'.execute()`、`new Thread()` 等写法，因此不采用。

- 允许的类型：`java.lang` 安全子集、`java.util`（不含并发、定时器、文件相关类型）、`java.time`、`java.math`、脚本 API、接口方法直接使用的宿主类型，以及扩展点通过 `allowedPackages` 声明的包
- 全局强制静态编译，脚本不得使用 `@CompileDynamic`
- 不从 classpath 查找其他 Groovy 源文件

扩展点可设为 `LENIENT`：只保留禁用清单与超时，不强制静态编译。此时没有类型信息，动态调用可以绕过禁用清单，防护明显弱于 `STRICT`。放宽只能在扩展点上声明，脚本自身不能绕过。

已知限制：`STRICT` 下 `obj[变量] = 值` 仍会按变量内容反射写属性，编译期无法区分它与 Map 赋值；`LENIENT` 下调用宿主对象的 `execute`、`print` 等受限名称会被拒绝，因为没有类型信息可供区分。

沙箱用于约束内部开发的误用，不作为对抗恶意代码的安全边界。

## 脚本编写规范

Groovy 4 兼容大部分 Java 语法，以下差异需遵守：

| 写法 | Groovy 行为 | 规范 |
| --- | --- | --- |
| `int[] a = {1, 2, 3}` | 编译失败（`{}` 为闭包） | 使用 `new int[]{1, 2, 3}` |
| 双引号字符串含 `$` | 按插值解析，可能编译失败 | 字符串默认用单引号，需插值时才用双引号 |
| `5 / 2` | 结果为 `2.5`（BigDecimal） | 整数除法使用 `intdiv()` 或显式转换 |
| `1.5` 字面量 | 类型为 `BigDecimal` | 浮点需显式声明类型；金额使用 `BigDecimal` 并指定精度 |
| `a == b` | 调用 `equals` / `compareTo` | 引用比较使用 `is()` |
| `'a'` | 字符串 | 字符需显式声明 `char` |
| `"""..."""` | 保留首个换行并做插值 | 不按 Java 文本块使用 |
| 方法重载 | 按运行时类型选择（含 `@CompileStatic`） | 避免对同名方法传入声明类型与运行时类型不一致的参数 |

语义差异无法由编译发现，脚本必须附带输入、输出样例测试。

## 交付范围

已实现：`iminling-script-engine`、`iminling-script`、上述能力与沙箱、classpath / 本地目录存储实现、单元测试与消费项目冒烟验证。

后续：JDK 8 与 Boot 2 适配、脚本中心、脚本测试工具与构建插件。

## 验证结论

- 类卸载：JDK 17、`MaxMetaspaceSize=64m` 下连续发布并执行 8000 个版本，Metaspace 稳定在 23MB 左右。
- 版本检查：消费项目未覆盖 Groovy 版本时，启动失败并提示修改方式。
- 尚未在真实业务负载和生产存储实现下验证。
