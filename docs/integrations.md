# 可选集成

[返回 README](../README.md) · [功能与用法](usage.md) · [配置参考](configuration.md)

`iminling-web` 将 MyBatis-Plus、Feign 和 LoadBalancer 标记为 optional；Redis 能力在独立模块 `iminling-redis` 中，见 [Redis 与分布式锁](#redis-与分布式锁)；RocketMQ 在独立模块 `iminling-rocketmq` 中，见 [RocketMQ](#rocketmq)。消费项目必须显式引入所需组件；不使用它们时，仅引入 `iminling-web` 即可启动基础 MVC 功能。

本页的版本与当前基线对应：Spring Boot 4.0.9、Spring Cloud 2025.1.4、MyBatis-Plus 3.5.16。示例依赖片段需合并到消费项目的 POM，并保留 Java 17 和参数名编译配置。

## MyBatis-Plus

### 依赖和数据源

```xml
<dependencies>
    <dependency>
        <groupId>com.baomidou</groupId>
        <artifactId>mybatis-plus-spring-boot4-starter</artifactId>
        <version>3.5.16</version>
    </dependency>
    <dependency>
        <groupId>com.baomidou</groupId>
        <artifactId>mybatis-plus-jsqlparser</artifactId>
        <version>3.5.16</version>
    </dependency>
    <dependency>
        <groupId>com.mysql</groupId>
        <artifactId>mysql-connector-j</artifactId>
        <scope>runtime</scope>
    </dependency>
</dependencies>
```

本库配置以 MyBatis-Plus 自动配置和分页插件类同时存在为条件，因此不要遗漏单独的 `mybatis-plus-jsqlparser`。数据库驱动由消费项目选择，不能依赖本库测试范围的 H2。

```yaml
spring:
  datasource:
    url: jdbc:mysql://localhost:3306/example
    username: ${DB_USERNAME}
    password: ${DB_PASSWORD}

mybatis:
  sql:
    log: false

mybatis-plus:
  configuration:
    map-underscore-to-camel-case: true
  refresh-mapper: false
```

Mapper 使用 MyBatis 标准 `@Mapper` 或消费项目自己的 `@MapperScan`。表结构、数据库权限与连接池参数由消费项目维护。

### 实体与时间字段填充

下面是 `ItemEntity.java`，对应业务表 `doc_item`；该表应包含 id、name、create_time、update_time 列。

```java
package example;

import com.baomidou.mybatisplus.annotation.*;
import java.time.LocalDateTime;

@TableName("doc_item")
public class ItemEntity {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String name;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
    @TableField(fill = FieldFill.UPDATE)
    private LocalDateTime updateTime;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public LocalDateTime getCreateTime() { return createTime; }
    public void setCreateTime(LocalDateTime value) { createTime = value; }
    public LocalDateTime getUpdateTime() { return updateTime; }
    public void setUpdateTime(LocalDateTime value) { updateTime = value; }
}
```

本库的 MetaObjectHandler 使用严格填充：INSERT 时尝试填充空的 `createTime`，UPDATE 时尝试填充空的 `updateTime`；字段类型为 LocalDateTime，并需配置相应 FieldFill 元数据。已有非 null 值不会强行覆盖，不是每次 UPDATE 都无条件重写时间。不会自动分配业务 ID。

业务提供自己的 MetaObjectHandler Bean 后，本库默认处理器退让。

### 分页与 Mapper

`ItemMapper.java`：

```java
package example;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ItemMapper extends BaseMapper<ItemEntity> {}
```

`ItemController.java`：

```java
package example;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.iminling.web.annotation.EnableResolve;
import com.iminling.web.constant.ResolveStrategy;
import com.iminling.web.page.*;
import org.springframework.web.bind.annotation.*;

@RestController
public class ItemController {
    private final ItemMapper mapper;

    public ItemController(ItemMapper mapper) { this.mapper = mapper; }

    @PostMapping("/db/items")
    @EnableResolve(ResolveStrategy.ALL)
    public PageResp<ItemEntity> list(PageModel pageModel) {
        Page<ItemEntity> page = mapper.selectPage(
                new Page<>(pageModel.getPageNum(), pageModel.getPageSize()),
                new QueryWrapper<>());
        return MPageBuilder.builder(page);
    }
}
```

请求示例为 `{"pageModel":{"pageNum":1,"pageSize":10}}`。PageModel 默认页码 1、每页 10 条；PageResp 包含 pageModel 和 list，MPageBuilder 从 IPage 复制分页元数据。getOffset() 计算 `(pageNum - 1) * pageSize`，不参与 JSON 输出。

本库默认分页插件固定为 MySQL 方言。其他数据库应提供自己的 MybatisPlusInterceptor Bean，并加入合适的分页插件；一旦提供业务拦截器，本库不会再自动补装分页插件。

### 批量写

Mapper 改为继承 `BatchMapper<T>` 即可获得三个批量方法，其余 Mapper 不受影响：

```java
package example;

import com.iminling.web.config.mybatis.BatchMapper;

public interface ItemMapper extends BatchMapper<ItemEntity> {}
```

| 方法 | SQL | 说明 |
| --- | --- | --- |
| `insertBatch(List<T>)` | 单条 `INSERT ... VALUES (...), (...)` | 写入除逻辑删除列外的全部字段，逻辑删除列使用数据库默认值；自增主键回填 |
| `upsertBatch(List<T>)` | `INSERT ... ON DUPLICATE KEY UPDATE col=VALUES(col)` | 唯一键冲突（或实体显式给出的主键冲突）时只更新普通字段；逻辑删除、`@Version` 和任何自动填充字段（如创建/更新人、时间）保持原值；不回填自增主键。仅 MySQL 兼容数据库 |
| `alwaysUpdateSomeColumnById(T)` | `UPDATE ... SET 全部字段 WHERE id=?` | null 值也会写入；实体含 `@Version` 时与 `updateById` 一样需要乐观锁插件 |

- 传入空列表会生成非法 SQL，调用方需先判断；单次条数受数据库 `max_allowed_packet` 等限制，大批量数据应分批调用。
- 批量 INSERT 写入列表中的字段，未赋值的字段写入 null 而不是使用列默认值。
- upsert 冲突时不更新填充字段，需要随更新刷新的时间列可在 MySQL 中声明 `ON UPDATE CURRENT_TIMESTAMP`。
- upsert 后需要主键时，按唯一键重新查询；MySQL 驱动按 `LAST_INSERT_ID` 推算的批量主键在存在冲突行时会错位，因此本库不回填。
- MySQL 8.0.20 起 `VALUES()` 函数标记为弃用但仍可用。
- 这些方法由本库注册的 `BatchSqlInjector` 注入；业务自己提供 `ISqlInjector` Bean 时本库退让，需要继承 `BatchSqlInjector` 才能保留这些方法。
- 默认语句超时使用 MyBatis 原生配置 `mybatis-plus.configuration.default-statement-timeout`（秒），事务超时由 MyBatis-Spring 自动应用；连接池指标的公共标签使用 Spring Boot 的 `management.metrics.tags.*`。本库不再另行封装。

### Map 键转换、SQL 日志与 XML 热加载

- Map 结果包装器在 `useCamelCaseMapping` 为 true 时，将下划线键名转换为驼峰。该条件取决于 MyBatis 的映射设置，不能仅凭注册了包装器就认为所有 Map 键都会转换。
- 本库以 ConfigurationCustomizer 设置 ObjectWrapperFactory。如果业务也定制相同属性，需要协调多个 customizer 的最终结果；这个 Bean 不按同类型自动退让。
- SQL 日志默认开启，记录语句、参数和耗时。用 `mybatis.sql.log=false` 关闭本库的 SqlInterceptor；它与 MyBatis 原生日志配置是不同入口。
- 慢 SQL 检测默认关闭。配置 `mybatis.sql.slow-threshold`（如 `500ms`）后，超过阈值的语句输出 WARN 日志，包含 Mapper 方法、耗时和 SQL，不包含参数；`mybatis.sql.slow-notice=true` 时同时发送通知；只有配置了 `app.notice.suppress-window` 才会按 Mapper 方法抑制重复，否则每条慢 SQL 都会在执行线程中同步通知，开启通知时应同时配置抑制窗口。`ErrorNotifier` 在首次出现慢 SQL 时才获取。Servlet 应用之外没有 `ErrorNotifier` Bean 时只记录日志。
- XML mapper 热加载默认关闭，按 MyBatis-Plus 的 `mapper-locations` 收集资源。启用后按秒轮询资源修改时间，Bean 销毁时停止后台任务。

开发期可显式开启：

```yaml
mybatis-plus:
  mapper-locations: classpath*:/mapper/**/*.xml
  refresh-mapper: true
  refresh-mapper-interval: 5
```

热加载依赖 MyBatis / MyBatis-Plus 的内部映射结构和资源时间戳，用于开发期修改 XML，不是生产环境无停机迁移机制。当前 H2 回归验证覆盖基础 Map 查询与 XML 重载，未代表所有动态 SQL、复杂缓存和生产数据库组合都已验证。

## Feign 与负载均衡

### 依赖与服务发现

消费项目导入对应的 Cloud BOM，并显式添加三个依赖：

```xml
<dependencyManagement>
    <dependencies>
        <dependency>
            <groupId>org.springframework.cloud</groupId>
            <artifactId>spring-cloud-dependencies</artifactId>
            <version>2025.1.4</version>
            <type>pom</type>
            <scope>import</scope>
        </dependency>
    </dependencies>
</dependencyManagement>

<dependencies>
    <dependency>
        <groupId>org.springframework.cloud</groupId>
        <artifactId>spring-cloud-starter-openfeign</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.cloud</groupId>
        <artifactId>spring-cloud-starter-loadbalancer</artifactId>
    </dependency>
    <dependency>
        <groupId>io.github.openfeign</groupId>
        <artifactId>feign-okhttp</artifactId>
    </dependency>
</dependencies>
```

本库没有注册中心或 Nacos 专用自动配置。使用服务名时，由消费项目选择与目标框架兼容的服务发现组件，并提供实际实例信息；仅添加 LoadBalancer 不会自动找到服务。

### 声明 Client

使用固定 URL 的最小 Client 示例 `ItemClient.java`：

```java
package example;

import com.iminling.web.config.value.ResultModel;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;

@FeignClient(name = "item-service", url = "${services.items.url}")
public interface ItemClient {
    record Item(String name) {}

    @GetMapping("/items/current")
    Item current();

    @GetMapping("/items/current")
    ResultModel<Item> currentEnvelope();
}
```

在消费项目通过 `FeignConfiguration.java` 启用扫描：

```java
package example;

import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableFeignClients(clients = ItemClient.class)
public class FeignConfiguration {}
```

```yaml
services:
  items:
    url: http://localhost:8081
```

请求映射放在方法上。需要按服务名发现实例时移除固定 url，并在业务项目配置服务发现。自定义 HTTP Client 基于官方 Feign OkHttp adapter；存在 LoadBalancerClient / LoadBalancerClientFactory Bean 时使用 FeignBlockingLoadBalancerClient 包装，否则使用直接 HTTP Client。

### 返回体解包

启用本库 Decoder 时：

| 方法返回类型 / 响应 | 行为 |
| --- | --- |
| `ResultModel<Item>` | 保留完整结构，由标准 Decoder 按泛型解码 |
| `Item`，响应为 `{"code":200,"data":{"name":"A"}}` | 提取 data 再交给标准 Decoder |
| `String`，data 为 JSON 字符串 | 直接返回 data 的字符串值 |
| 空 body、JSON null 或 data 为 null | 返回 null |
| 普通 JSON，如 `{"name":"A"}` | 不解包，交回标准 Decoder |

解包用 code / data 两个字段的存在性识别结构，不校验业务 code 是否成功。需要将业务失败码变成异常时，由消费项目明确处理；Feign 的非 2xx 响应仍走其错误处理流程。该 Decoder 会先读取和解析 JSON，不是任意纯文本或大文件流式传输的解码器。

本库还提供 WebMvcRegistrations，避免 FeignClient 接口被识别成 MVC Controller。如果业务有自己的 WebMvcRegistrations，需要协调实现，不能假设这一项会按同类型 Bean 自动退让。

### 开关与定制

- `app.customize.feign=false` 关闭整组本库 Feign 自动配置，不只关闭 data 解包；Spring Cloud 本身是否创建默认 Client / Decoder 由它自己的配置决定。
- 已有业务 Client / Decoder Bean 时，本库对应默认 Bean 退让。业务自己提供 Client 时，需自行确认负载均衡和超时语义。
- 默认 Feign Client 的 OkHttp 连接失败重试关闭；连接、读取超时由官方 adapter 根据 Feign Request.Options 处理。业务可用目标 OpenFeign 版本支持的 `spring.cloud.openfeign.client.config` 设置各 Client 参数，或用 `app.http.timeout.rules` 按客户端名称和路径覆盖，见[HTTP 超时规则](configuration.md#http-超时规则)。

真实服务发现、注册中心与远端调用需要在消费项目验收；仓库已有测试覆盖响应解包和本地 HTTP 请求，不替代外部环境验证。

### 标签路由

Feign 调用按请求标签选择服务实例，可用于灰度发布，或联调时把请求引到指定机器。默认关闭。

例如订单服务有一个正式实例和一个 `gray` 实例：

| 请求标签 | 有 gray 实例 | gray 实例下线后 |
| --- | --- | --- |
| `gray` | gray 实例 | 正式实例 |
| 无 | 正式实例 | 正式实例 |
| `blue`（没有对应实例） | 正式实例 | 正式实例 |

没有正式实例可用时，调用失败并抛出 `FeignException.ServiceUnavailable`，不会转到其他标签的实例。

**第 1 步：在链路上的每个服务开启。**

```yaml
app:
  tag-routing:
    enabled: true
```

标签请求头会自动透传，不需要加入 `app.context.headers`。标签路由依赖上下文传播，traceId 默认开启时已自动启用；关闭了 traceId 的服务需要设置 `app.context.enabled=true`，否则启动失败。

**第 2 步：给灰度实例设置标签。** 标签写在注册中心的实例 metadata 中，正式实例不设置。以 Nacos 和 Eureka 为例，任选其一：

```yaml
# Nacos
spring.cloud.nacos.discovery.metadata.tag: gray

# Eureka
eureka.instance.metadata-map.tag: gray
```

**第 3 步：请求带上标签。**

```bash
curl -H 'X-Route-Tag: gray' http://localhost:8080/orders/1
```

标签区分大小写，只能包含字母、数字、`.`、`_`、`-`，最长 64 个字符；不符合时按没有标签处理。请求头和 metadata 键可以修改，见[配置参考](configuration.md#本库读取的配置项)。

**实例自己发起的调用：** 定时任务、消息消费等调用没有请求标签，这时使用本实例在注册中心 metadata 中的标签。因此 gray 实例发起的调用会继续走 gray 链路；正式实例没有标签，行为不变。请求带了标签时以请求为准。本实例的标签取自注册组件提供的注册信息，Nacos、Eureka 等都会提供；没有注册组件时按正式实例处理。

**上线顺序：** 先在所有调用方开启标签路由，再启动灰度实例。没有开启的调用方仍会把正式流量分到灰度实例。

使用时注意：

- **网关**：网关到第一个服务这一跳不归本库处理，需要网关自己按标签转发。网关还应删除外部请求中的标签头，避免外部用户进入灰度实例。
- **消息和定时任务**：只影响 Feign 调用的去向。灰度实例仍会消费正式消息、执行定时任务；使用 [RocketMQ](#rocketmq) 模块时标签会随消息传递，消费后发起的调用仍按标签选择实例。
- **异步线程**：标签保存在当前线程，切换线程时按[跨服务上下文传播](usage.md#跨服务上下文传播)传递，否则按没有标签处理。
- **固定 URL**：`@FeignClient` 配置了 `url` 时不选择实例，标签不起作用。
- **其他负载均衡客户端**：`@LoadBalanced` 的 RestTemplate 等共用同一套实例列表，开启后也会按规则筛选，但不会自动带标签，因此只走正式实例。
- **其他选择规则**：区域优先、健康检查等先执行，标签在其结果中筛选。自定义 `ReactorLoadBalancer` 需要通过 `ServiceInstanceListSupplier.get(request)` 获取实例，否则取不到标签。

请求没有进入预期实例时，依次检查：调用方是否开启、入站请求是否带标签头、注册中心里实例的 metadata 是否正确、调用是否切换了线程。

## Redis 与分布式锁

### 依赖

```xml
<dependency>
    <groupId>com.iminling</groupId>
    <artifactId>iminling-redis</artifactId>
    <version>3.0.0-SNAPSHOT</version>
</dependency>
<!-- 使用 @DistributedLock 时 -->
<dependency>
    <groupId>org.redisson</groupId>
    <artifactId>redisson</artifactId>
    <version>4.8.0</version>
</dependency>
```

连接按 Spring Boot 的 `spring.data.redis.*` 配置。模块不依赖 `iminling-web`，非 Web 应用也可以使用。

### RedisTemplate 与 key 前缀

- 本模块注册名为 `redisTemplate` 的 `RedisTemplate<String, Object>`：key 为字符串，值和 Hash 值用 Jackson 3 序列化为 JSON。没有写入类型信息，读出的对象是 Map、List、字符串或数值，需要实体类型时用 `JsonUtil.convert()` 转换，或自行定义带类型的模板。业务已有同名 Bean 时本模块退让；同时使用 Redisson 官方 starter 时，本模块的模板先注册，starter 的同名模板退让。
- 配置 `app.redis.key-prefix` 后，`redisTemplate` 与 `StringRedisTemplate` 的 key 都会自动加该前缀，读出 key（如 `keys`）时去掉前缀；Hash 内部字段名不加前缀。`scan` 的匹配模式不经过 key 序列化器，需要自行拼上前缀，且不带模式时会返回其他应用的 key。未配置时 `StringRedisTemplate` 仍由 Spring Boot 提供。
- 缓存前缀使用 Spring Boot 的 `spring.cache.redis.key-prefix`；Redisson 客户端可在自己的 `Config` 上设置 `new PrefixNameMapper(prefix)`。

```yaml
spring:
  data:
    redis:
      host: localhost
app:
  redis:
    key-prefix: "order-service:"
```

### 分布式锁

存在 `RedissonClient` Bean 时启用。RedissonClient 由业务配置或 Redisson 官方 starter 提供，本模块不创建客户端。

```java
package example;

import com.iminling.redis.lock.DistributedLock;
import org.springframework.stereotype.Service;

@Service
public class PayService {
    @DistributedLock(name = "order-pay", key = "#orderId", waitTime = 500)
    public void pay(long orderId) {
        // 同一 orderId 同时只有一个实例执行
    }
}
```

| 属性 | 默认值 | 说明 |
| --- | --- | --- |
| `name` | 类全名.方法名 | 锁名称，最终 key 为 `lock:<name>[:<key>]` |
| `key` | 空 | SpEL，可用 `#参数名`；结果为 null 时抛 IllegalStateException，不会退化为全局锁 |
| `waitTime` | `0` | 获取锁的等待时间，0 表示不等待 |
| `leaseTime` | `-1` | 持有时间，-1 由 Redisson 看门狗续期直到方法结束 |
| `timeUnit` | 毫秒 | 上面两个时间的单位 |

- 获取失败时默认抛出 `LockAcquireException`，方法不会执行；注册 `LockFailureHandler` Bean 可改为返回其他结果。
- 锁切面的顺序为 `LockAutoConfiguration.ADVISOR_ORDER`，排在默认顺序的事务、缓存切面之外，同一方法同时标注 `@Transactional` 时先加锁、事务提交后再释放。
- 方法结束后只释放当前线程持有的锁，释放失败（锁已过期或 Redis 不可用）只记录 WARN 日志，不改变方法结果；指定 `leaseTime` 且方法执行超过该时间时，锁可能已被自动释放并被其他实例获取。
- 注解通过 Spring AOP 代理生效：同一个类内部的 this 调用、非 public 方法不会加锁。
- 编程式调用使用 `LockTemplate.execute(key, waitTime, leaseTime, unit, supplier)`；实现 `LockClient` 并注册为 Bean 可替换底层实现。

## RocketMQ

`iminling-rocketmq` 基于 RocketMQ 官方客户端，提供方法级监听、发送工具、收发扩展点和上下文传递。不依赖 `rocketmq-spring-boot-starter`，可连接 4.x 和 5.x 的 Broker。

### 依赖与配置

```xml
<dependency>
    <groupId>com.iminling</groupId>
    <artifactId>iminling-rocketmq</artifactId>
    <version>3.0.0-SNAPSHOT</version>
</dependency>
```

```yaml
spring:
  application:
    name: order-service       # 默认的发送组和消费组前缀
app:
  rocketmq:
    name-server: 127.0.0.1:9876
    namespace: test           # 可选，多个环境共用一套集群时配置
```

配置 `name-server` 后启用；没有配置时模块不生效。全部配置项见[配置参考](configuration.md#本库读取的配置项)。

客户端会传递引入 Netty、gRPC、OpenTelemetry 等依赖，Netty 版本由 Spring Boot 统一管理。

### 发送消息

```java
@Service
public class OrderService {
    private final MqSender sender;

    public OrderService(MqSender sender) {
        this.sender = sender;
    }

    public void create(Order order) {
        sender.send("order", "created", order);                                    // 同步发送
        sender.send("order", "created", order, SendOptions.keys(order.no()));       // 带业务键，便于在控制台查询
        sender.send("order", "paid", order, SendOptions.orderKey(order.id()));      // 顺序消息
        sender.send("order", "timeout", order, SendOptions.NONE.withDelayLevel(4)); // 延时等级 4，默认为 30 秒
        sender.sendAsync("order", "created", order);                                // 异步发送，返回 CompletableFuture
    }
}
```

- 消息体：String 和 byte[] 原样发送，其他对象转成 JSON。JSON 沿用本库约定，Long 写成字符串，其他语言的消费者需要注意。
- 失败：同步发送失败抛出 `MqException`，异步发送失败时 future 以该异常结束。发送端按 `retry-times` 自动重试。
- 返回状态不是 `SEND_OK` 时只写警告日志，不抛异常：这时消息已写入 Broker，只是刷盘或主从同步超时，仍可能被消费，调用方重试会产生重复消息。

### 消费消息

```java
@Component
public class OrderListener {
    @MqListener(topic = "order", tag = "created")
    public void onCreated(Order order) { ... }

    @MqListener(topic = "order", tag = "paid", group = "order-service-paid", mode = ConsumeMode.ORDERLY)
    public void onPaid(Order order, MessageExt message) { ... }  // 需要消息 ID、keys 时加 MessageExt 参数

    @MqListener(topic = "config", mode = ConsumeMode.BROADCASTING)
    public void onConfigChanged(String text) { ... }
}
```

- **参数**：一个消息内容参数，外加可选的 `MessageExt`。内容类型为 String 或 byte[] 时直接取消息体，其他类型按 JSON 解析，支持 `List<Order>` 这类泛型。
- **标签**：`tag` 默认为 `*`，表示该主题下其他方法没有声明的标签。
- **消费组**：默认为“服务名-主题”，同一消费组的方法合用一个消费者。同组的方法必须使用相同的消费方式；同组内同一主题和标签只能有一个方法；同组各实例的监听方法必须一致，否则 RocketMQ 会出现订阅不一致。
- **失败**：方法抛出异常即为失败。集群消费由 RocketMQ 稍后重试，超过 `max-reconsume-times` 后进入死信队列；顺序消费会暂停该队列后重试，期间该队列后面的消息都要等待；广播消费失败不重试。消息体无法解析成参数类型时同样按失败处理。
- **启动校验**：参数不合法、同组消费方式不一致、重复监听、未配置服务名又没有指定 `group`，都会在启动时报错。
- **日志**：消费失败只记录主题、标签、消息 ID 和重试次数，不记录消息内容。

消费者在应用启动完成后才开始拉取消息，关闭时先于发送端停止。连不上 NameServer 时应用启动失败；单元测试等不连接 Broker 的场景，可设置 `app.rocketmq.consumer.enabled=false` 只关闭消费者，发送端仍会创建。延迟初始化的 Bean 中的监听方法不会被识别。

### 名称与环境隔离

主题和消费组按代码中写的名称使用，不拼接环境名，也不按消费方式加前缀。

- 各环境使用独立集群时，不需要额外配置。
- 多个环境共用一套集群时，每个环境配置不同的 `app.rocketmq.namespace`。客户端会把命名空间加在主题和消费组前，例如 `test%order`，代码和日志中仍使用原名。
- 与其他系统约定好的主题，对方也要使用相同的命名空间，或双方都不使用。

### 上下文传递

引入 `iminling-web` 时，发送消息会把 `ContextHolder` 中的上下文写入消息属性，消费时恢复，处理完清理。传递哪些键与 HTTP 一致：开启[上下文传播](usage.md#跨服务上下文传播)后的 `app.context.headers`，以及开启[标签路由](#标签路由)后的路由标签。因此带 gray 标签的请求发出的消息，消费后继续调用其他服务时仍会走 gray 链路。

只消费消息、不提供 HTTP 接口的服务同样会传递上下文。消息没有带 traceId 时，消费时生成新的。含控制字符的值不会写入消息。

### 扩展

实现 `MqInterceptor` 并注册为 Bean，可以在发送前写入消息属性，或在消费前后做统一处理，例如链路追踪、耗时统计。多个实现按 Bean 顺序执行，消费后处理按相反顺序执行。上下文拦截器最先执行，其他实现在消费前后都能读取上下文。

### 暂不支持

- 事务消息，后续单独提供。
- 开启 ACL 的集群（AccessKey / SecretKey）。
- 批量发送和批量消费；每次只处理一条消息。

## Groovy 脚本引擎

引入 `iminling-script` 后，宿主可以把一个 Java 接口声明为扩展点，由脚本按租户、任务等范围提供实现，并在运行时更新。设计说明见[脚本能力方案](plan/script-engine.md)。

### 依赖与 Groovy 版本

```xml
<properties>
    <!-- Spring Boot 4 默认管理 Groovy 5，脚本引擎只支持 4.0.x -->
    <groovy.version>4.0.33</groovy.version>
</properties>

<dependency>
    <groupId>com.iminling</groupId>
    <artifactId>iminling-script</artifactId>
    <version>3.0.0-SNAPSHOT</version>
</dependency>
```

`groovy.version` 只对继承 `spring-boot-starter-parent` 的项目有效。只导入 Boot BOM 的项目，需要在 `dependencyManagement` 中、Boot BOM 之前导入 4.0.x 的 `org.apache.groovy:groovy-bom`。版本不对时应用启动失败并给出提示。

运行脚本的应用需要设置 `-XX:MaxMetaspaceSize`，使旧版本脚本的类能及时回收。

### 声明与调用扩展点

```java
package example;

import com.iminling.script.api.Capability;
import com.iminling.script.api.ExtensionPoint;
import com.iminling.script.api.FailurePolicy;

@ExtensionPoint(
        name = "order.discount",
        timeout = "500ms",
        failure = FailurePolicy.USE_DEFAULT,
        scopes = {"shop", "company"},
        capabilities = {Capability.HTTP, Capability.SECRETS})
public interface DiscountRule {
    java.math.BigDecimal apply(java.math.BigDecimal amount);
}
```

```java
DiscountRule rule =
        scriptRuntime.get(DiscountRule.class, Scope.of("company", companyId).and("shop", shopId));
BigDecimal result = rule.apply(amount);
```

- 实现该接口的 Spring Bean 自动注册为默认实现，每个扩展点最多一个；没有匹配的绑定时调用。
- 先查 shop + company 的绑定，再查 company 的绑定；没有绑定也没有默认实现时按失败策略处理，`FAIL` 抛出 `ScriptException`。
- 脚本在扩展点独立的线程池中执行，不在调用方的事务和 ThreadLocal 中；MDC 会传递，引入 `iminling-web` 时上下文也会传递。
- 首次调用的读取和编译在调用线程上进行，不计入 `timeout`。

### 编写脚本

```groovy
import com.iminling.script.api.ScriptContext
import example.DiscountRule

class CompanyDiscount implements DiscountRule {
    static class Params {
        BigDecimal rate
    }

    private final ScriptContext ctx

    CompanyDiscount(ScriptContext ctx) {
        this.ctx = ctx
    }

    @Override
    BigDecimal apply(BigDecimal amount) {
        return amount * ctx.params(Params).rate
    }
}
```

一个脚本必须有且只有一个扩展点实现类，可以包含辅助类，不能有类外语句。JSON 沿用 `JsonUtil` 的规则，Long 会输出为字符串；对接方要求数字时，提供自己的 `ScriptJsonFactory` Bean。Groovy 与 Java 的语义差异见[脚本编写规范](plan/script-engine.md#脚本编写规范)。

### 提供脚本与绑定

开发和测试可以配置 `app.script.location`，目录结构如下：

```
scripts/
  artifacts/discount/1.groovy
  bindings/order.discount/company=1.properties
  bindings/order.discount/shop=9,company=1.properties
```

```properties
artifact=discount
version=1
params={"rate":0.8}
secrets=partner-key
hosts=api.example.com
```

生产环境由业务实现 `ArtifactSource` 和 `BindingSource` 两个 Bean，从数据库或配置中心读取。同一制品名称和版本的内容发布后不要修改，变更应发布新版本并更新绑定。

绑定结果会一直缓存，包括“没有绑定”。新增、修改或停用绑定后，需要在每个应用实例上调用 `scriptRuntime.refresh("order.discount")` 或 `refresh()`，通常由变更消息触发，并加一个定时任务兜底。

### 对外接口按客户定制

开启后，存在绑定脚本的客户请求会在参数绑定之前交给脚本处理，controller 不需要修改；其余请求和内部调用行为不变。设计说明见[对外接口按客户定制方案](plan/script-api.md)。

```yaml
app:
  script:
    api:
      enabled: true
    points:
      "[api.customize]":
        max-concurrency: 40
        timeout: 3s
```

业务提供客户识别，账号不存在或已停用时返回 null：

```java
@Bean
ApiCustomerResolver apiCustomerResolver(AccountService accounts) {
    return appKey -> accounts.findEnabledCustomerId(appKey);
}
```

业务验签过滤器排在 `ApiScriptFilter` 之后，并跳过脚本已验签的请求：

```java
if (ApiScriptRequests.isVerified(request)) {
    // 客户身份只能取自 ApiScriptRequests.customer(request)，不要再从请求中读取
    chain.doFilter(request, response);
    return;
}
```

脚本示例，`handleResponse` 可以不写：

```groovy
import com.iminling.script.api.ScriptContext
import com.iminling.script.web.ApiRequest
import com.iminling.script.web.ApiRequestResult
import com.iminling.script.web.ApiResponse
import com.iminling.script.web.ApiResponseResult
import com.iminling.script.web.ApiScript

class PartnerApi implements ApiScript {
    private final ScriptContext ctx

    PartnerApi(ScriptContext ctx) {
        this.ctx = ctx
    }

    @Override
    ApiRequestResult handleRequest(ApiRequest request) {
        String expected = ctx.crypto().hmacSha256Hex(request.body, ctx.secret('partner-key'))
        if (expected != request.header('X-Sign')) {
            return ApiRequestResult.reject(401, '{"code":401,"message":"签名错误"}')
        }
        Map<String, Object> input = ctx.json().readMap(request.body)
        return ApiRequestResult.verified(ctx.json().write([name: input['task_name']]))
    }

    @Override
    ApiResponseResult handleResponse(ApiResponse response) {
        Map<String, Object> result = ctx.json().readMap(response.body)
        return ApiResponseResult.of(ctx.json().write([ret: result['code'], data: result['data']]))
    }
}
```

绑定的扩展点名称为 `api.customize`，范围为“接口 + 客户”或“客户”。使用 `app.script.location` 时，文件名中的接口需要 URL 编码，例如 `api=POST+%2Fv1%2Ftask%2F%7Bid%7D,customer=1001.properties`。
