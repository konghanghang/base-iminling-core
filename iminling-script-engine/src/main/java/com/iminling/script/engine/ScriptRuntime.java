package com.iminling.script.engine;

import com.iminling.script.api.*;
import com.iminling.script.api.ScriptException.Reason;
import com.iminling.script.spi.*;

import groovy.lang.GroovySystem;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

/** 脚本运行时入口，线程安全，一个应用通常只创建一个实例。 */
public final class ScriptRuntime implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(ScriptRuntime.class);
    private final Map<Class<?>, Point> points = new ConcurrentHashMap<>();
    private final Map<String, Class<?>> names = new ConcurrentHashMap<>();
    private final Map<Class<?>, Object> defaults = new ConcurrentHashMap<>();
    private final ScriptServices services;
    private final List<ScriptListener> listeners;
    private final ScriptTaskWrapper wrapper;
    private final BindingResolver resolver;
    private volatile boolean closed;

    private ScriptRuntime(Builder builder) {
        requireGroovy4(GroovySystem.getVersion());
        this.services =
                new ScriptServices(
                        builder.http,
                        builder.crypto,
                        builder.secrets,
                        builder.cache,
                        builder.clock);
        this.listeners = List.copyOf(builder.listeners);
        this.wrapper = builder.wrapper;
        this.resolver =
                new BindingResolver(
                        builder.bindings,
                        builder.artifacts,
                        new ScriptCompiler(builder.classCacheSize, this::compileFailed),
                        builder.json,
                        builder.bindingCacheSize);
    }

    public static Builder builder(BindingSource bindings, ArtifactSource artifacts) {
        return new Builder(bindings, artifacts);
    }

    static void requireGroovy4(String version) {
        if (!version.startsWith("4."))
            throw new IllegalStateException(
                    "脚本引擎只支持 Groovy 4.0.x，当前为 " + version
                            + "；继承 Spring Boot 父 POM 的项目请设置属性 groovy.version，"
                            + "只导入 BOM 的项目请在其之前导入 4.0.x 的 groovy-bom");
    }

    /** 注册扩展点的默认实现，在没有绑定或失败策略为 USE_DEFAULT 时调用；每个扩展点只能注册一个。 */
    public <T> void registerDefault(Class<T> type, T implementation) {
        point(type);
        if (defaults.putIfAbsent(type, type.cast(implementation)) != null)
            throw new IllegalStateException("扩展点 " + type.getName() + " 重复注册默认实现");
    }

    /** 返回指定范围的扩展点代理，可重复使用；每次调用方法时重新解析绑定。 */
    public <T> T get(Class<T> type, Scope scope) {
        Point point = point(type);
        return type.cast(
                Proxy.newProxyInstance(
                        type.getClassLoader(),
                        new Class<?>[] {type},
                        new PointHandler(this, point, scope)));
    }

    /** 判断对象是否为 {@link #get} 返回的代理。 */
    public static boolean isProxy(Object target) {
        return Proxy.isProxyClass(target.getClass())
                && Proxy.getInvocationHandler(target) instanceof PointHandler;
    }

    /** 预编译扩展点已有的绑定，需要 BindingSource 支持列出范围；失败只记录日志。 */
    public void preload(Class<?>... types) {
        for (Class<?> type : types) resolver.preload(point(type).definition);
    }

    /** 重新读取全部已缓存的绑定；绑定未变化时不重新读取制品，新版本不可用时继续使用原版本。 */
    public void refresh() {
        resolver.refresh(null);
    }

    /** 只刷新一个扩展点。 */
    public void refresh(String point) {
        resolver.refresh(Objects.requireNonNull(point, "point"));
    }

    @Override
    public void close() {
        closed = true;
        points.values().forEach(point -> point.executor.close());
    }

    private Point point(Class<?> type) {
        return points.computeIfAbsent(
                type,
                key -> {
                    PointDefinition definition = new PointDefinition(key);
                    Class<?> existing = names.putIfAbsent(definition.getName(), key);
                    if (existing != null && existing != key)
                        throw new IllegalStateException(
                                "扩展点名称重复: " + definition.getName() + ", " + existing.getName()
                                        + ", " + key.getName());
                    return new Point(definition, new PointExecutor(definition));
                });
    }

    private Object invoke(Point point, Scope scope, Method method, Object[] args) throws Throwable {
        Object fallback = defaults.get(point.definition.getType());
        FailurePolicy policy = point.definition.getSettings().failure();
        if (policy == FailurePolicy.USE_DEFAULT && fallback == null)
            throw new IllegalStateException(
                    "扩展点 " + point.definition.getName() + " 的失败策略为 USE_DEFAULT，但没有注册默认实现");
        ScriptException failure = null;
        try {
            if (closed) throw new ScriptException(Reason.REJECTED, "脚本运行时已关闭");
            LoadedScript script = resolver.resolve(point.definition, scope);
            if (script != null) return execute(point, script, method, args);
            if (fallback == null)
                throw new ScriptException(
                        Reason.NOT_BOUND,
                        "扩展点 " + point.definition.getName() + " 没有匹配的绑定和默认实现, 范围: "
                                + scope.asMap());
        } catch (ScriptException error) {
            failure = error;
        }
        // 默认实现自身的异常直接抛给调用方，不按脚本失败处理
        if (failure == null) return call(fallback, method, args);
        if (policy == FailurePolicy.FAIL || failure.getReason() == Reason.INTERRUPTED)
            throw failure;
        LOG.warn(
                "脚本调用失败, 按 {} 处理, 扩展点:{}, 原因:{}, {}",
                policy,
                point.definition.getName(),
                failure.getReason(),
                MaskingScriptLog.mask(describe(failure)));
        return policy == FailurePolicy.USE_DEFAULT
                ? call(fallback, method, args)
                : emptyValue(method.getReturnType());
    }

    private Object execute(Point point, LoadedScript script, Method method, Object[] args) {
        long start = System.nanoTime();
        long deadline = start + point.definition.getTimeout().toNanos();
        Reason reason = null;
        try {
            var context = new DefaultScriptContext(point.definition, script, services, deadline);
            Callable<Object> task =
                    () -> {
                        try {
                            return call(script.compiled().newInstance(context), method, args);
                        } catch (Exception | Error error) {
                            throw error;
                        } catch (Throwable error) {
                            throw new InvocationTargetException(error);
                        }
                    };
            return point.executor.execute(wrapper.wrap(task), deadline);
        } catch (ScriptException error) {
            reason = error.getReason();
            throw error;
        } catch (ExecutionException error) {
            reason = Reason.EXECUTION;
            Throwable cause = error.getCause();
            if (cause instanceof InvocationTargetException wrapped) cause = wrapped.getCause();
            if (cause instanceof OutOfMemoryError fatal) throw fatal;
            throw new ScriptException(
                    reason,
                    "脚本 " + script.artifact().getName() + ":" + script.artifact().getVersion()
                            + " 执行失败: " + cause,
                    cause);
        } finally {
            Reason result = reason;
            Duration elapsed = Duration.ofNanos(System.nanoTime() - start);
            publish(
                    listener ->
                            listener.onInvocation(
                                    point.definition.getName(), script.artifact(), result, elapsed));
        }
    }

    private static Object call(Object target, Method method, Object[] args) throws Throwable {
        try {
            method.trySetAccessible();
            return method.invoke(target, args);
        } catch (InvocationTargetException error) {
            throw error.getCause();
        }
    }

    private static Object invokeObjectMethod(
            Point point, Scope scope, Object proxy, Method method, Object[] args) {
        return switch (method.getName()) {
            case "equals" -> proxy == args[0];
            case "hashCode" -> System.identityHashCode(proxy);
            default -> "ScriptExtension[" + point.definition.getName() + scope.asMap() + "]";
        };
    }

    // 附带脚本中的出错行号，不输出完整堆栈
    private static String describe(ScriptException failure) {
        Throwable cause = failure.getCause();
        if (failure.getReason() != Reason.EXECUTION || cause == null) return failure.getMessage();
        return Arrays.stream(cause.getStackTrace())
                .filter(frame -> "Script.groovy".equals(frame.getFileName()))
                .findFirst()
                .map(frame -> failure.getMessage() + " (第 " + frame.getLineNumber() + " 行)")
                .orElse(failure.getMessage());
    }

    private static Object emptyValue(Class<?> type) {
        if (type == Optional.class) return Optional.empty();
        if (type == Map.class) return Map.of();
        if (type == Set.class) return Set.of();
        if (type == List.class || type == Collection.class || type == Iterable.class)
            return List.of();
        if (!type.isPrimitive() || type == void.class) return null;
        // 基本类型数组的元素初始为零值
        return java.lang.reflect.Array.get(java.lang.reflect.Array.newInstance(type, 1), 0);
    }

    private void compileFailed(String point, ScriptArtifact artifact, ScriptException error) {
        publish(listener -> listener.onCompileFailure(point, artifact, error));
    }

    private void publish(Consumer<ScriptListener> event) {
        for (ScriptListener listener : listeners) {
            try {
                event.accept(listener);
            } catch (RuntimeException error) {
                LOG.warn("脚本事件监听器执行失败: {}", listener.getClass().getName(), error);
            }
        }
    }

    private record Point(PointDefinition definition, PointExecutor executor) {}

    private record PointHandler(ScriptRuntime runtime, Point point, Scope scope)
            implements InvocationHandler {
        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            return method.getDeclaringClass() == Object.class
                    ? invokeObjectMethod(point, scope, proxy, method, args)
                    : runtime.invoke(point, scope, method, args);
        }
    }

    /** 运行时配置，除两个存储外均为可选。 */
    public static final class Builder {
        private final BindingSource bindings;
        private final ArtifactSource artifacts;
        private final List<ScriptListener> listeners = new ArrayList<>();
        private ScriptJsonFactory json = () -> null;
        private ScriptHttpClient http;
        private ScriptCrypto crypto;
        private SecretProvider secrets;
        private ScriptCacheStore cache = new LocalCacheStore();
        private Clock clock = Clock.systemDefaultZone();
        private ScriptTaskWrapper wrapper =
                new ScriptTaskWrapper() {
                    @Override
                    public <T> Callable<T> wrap(Callable<T> task) {
                        return task;
                    }
                };
        private int classCacheSize = 500;
        private int bindingCacheSize = 10_000;

        private Builder(BindingSource bindings, ArtifactSource artifacts) {
            this.bindings = Objects.requireNonNull(bindings, "bindings");
            this.artifacts = Objects.requireNonNull(artifacts, "artifacts");
        }

        public Builder json(ScriptJsonFactory json) {
            this.json = json;
            return this;
        }

        public Builder http(ScriptHttpClient http) {
            this.http = http;
            return this;
        }

        public Builder crypto(ScriptCrypto crypto) {
            this.crypto = crypto;
            return this;
        }

        public Builder secrets(SecretProvider secrets) {
            this.secrets = secrets;
            return this;
        }

        /** 默认使用进程内缓存。 */
        public Builder cache(ScriptCacheStore cache) {
            this.cache = cache;
            return this;
        }

        public Builder clock(Clock clock) {
            this.clock = clock;
            return this;
        }

        public Builder taskWrapper(ScriptTaskWrapper wrapper) {
            this.wrapper = wrapper;
            return this;
        }

        public Builder listener(ScriptListener listener) {
            this.listeners.add(listener);
            return this;
        }

        /** 编译结果缓存数量。 */
        public Builder classCacheSize(int size) {
            this.classCacheSize = size;
            return this;
        }

        /** 绑定缓存数量，包含没有绑定的范围。 */
        public Builder bindingCacheSize(int size) {
            this.bindingCacheSize = size;
            return this;
        }

        public ScriptRuntime build() {
            return new ScriptRuntime(this);
        }
    }
}
