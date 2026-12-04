# iminling-script

可热更新的 Groovy 脚本扩展点，适用于 Spring Boot 4。本页只列接入注意事项，用法见[接入说明](../docs/integrations.md#groovy-脚本引擎)，设计见[脚本能力方案](../docs/plan/script-engine.md)，配置项见[配置参考](../docs/configuration.md)。

## 接入必做

1. **固定 Groovy 4.0.x**。Spring Boot 4 默认管理 Groovy 5，版本不对时应用启动失败。
   - 继承 `spring-boot-starter-parent`：设置属性 `<groovy.version>4.0.33</groovy.version>`。
   - 只导入 Boot BOM：在 `dependencyManagement` 中、Boot BOM 之前导入 4.0.x 的 `org.apache.groovy:groovy-bom`。
2. **设置 `-XX:MaxMetaspaceSize`**。Groovy 用软引用缓存类信息，不设上限时旧版本脚本的类迟迟不会回收。
3. **绑定变更后刷新每个应用实例**。绑定会一直缓存，“没有绑定”的结果也会缓存；新增、修改或停用绑定后都要调用 `ScriptRuntime.refresh(...)`，建议由变更消息触发，并加定时任务兜底。
4. **生产环境自行实现 `ArtifactSource` 和 `BindingSource`**。`app.script.location` 只用于开发和测试。

## 运行行为

- 脚本在扩展点独立的线程池中执行，不在调用方的事务和 ThreadLocal 中。
- 首次调用的读取和编译在调用线程上进行，不计入扩展点超时。
- 同一制品名称和版本的内容发布后不要修改，变更应发布新版本并更新绑定。
- 刷新到的新版本不可用时，继续使用上一个可用版本。
- HTTP 默认不重试，`retry(n)` 只用于可重复执行的接口。
- JSON 中的 Long 输出为字符串；对接方要求数字时，提供自己的 `ScriptJsonFactory` Bean。

## 对外接口按客户定制

`app.script.api.enabled=true` 开启，用法见[接入说明](../docs/integrations.md#对外接口按客户定制)。

- **先升级所有调用方，再在服务端开启**。内部调用靠 `X-Internal-Call` 请求头识别，默认 RestTemplate 与 Feign Client 自动携带；自建的 HTTP 客户端和非 Java 服务需要自行添加，否则会被当作客户请求。
- **内部请求头不能作为鉴权依据**，客户可以伪造；有网关时在入口删除外部传入的同名头。
- **脚本返回 `verified` 前必须完成验签**。appKey 会出现在 URL 中，不是秘密。
- 业务验签过滤器必须排在脚本过滤器之后，并判断 `ApiScriptRequests.isVerified(request)`；已验签的请求，客户身份只能取自 `ApiScriptRequests.customer(request)`。
- 响应脚本失败时业务已经执行，创建类接口需要自行防重复提交。

## 沙箱限制

- 沙箱只约束内部开发的误用，**不能用于运行不可信的脚本**。
- `STRICT`（默认）下，`obj[变量] = 值` 仍会按变量内容反射写属性。
- `LENIENT` 没有静态类型检查，防护明显弱于 `STRICT`；调用宿主对象上名为 `execute`、`print` 等的受限方法会被拒绝。
