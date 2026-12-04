package com.iminling.script.autoconfigure;

import com.iminling.script.api.ExtensionPoint;
import com.iminling.script.api.ScriptCrypto;
import com.iminling.script.engine.PointOptions;
import com.iminling.script.engine.ScriptRuntime;
import com.iminling.script.spi.*;
import com.iminling.web.context.ContextSnapshot;
import com.iminling.web.notice.ErrorNotifier;

import io.micrometer.core.instrument.MeterRegistry;

import org.springframework.aop.scope.ScopedProxyUtils;
import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.ClassUtils;

import java.util.concurrent.Callable;

/** 存在制品和绑定存储 Bean 时创建脚本运行时。 */
@AutoConfiguration(after = ScriptSourceAutoConfiguration.class)
@ConditionalOnBean({ArtifactSource.class, BindingSource.class})
public class ScriptAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean
    public ScriptJsonFactory scriptJsonFactory() {
        return JacksonScriptJson::new;
    }

    @Bean
    @ConditionalOnMissingBean
    public ScriptHttpClient scriptHttpClient() {
        return new OkHttpScriptClient();
    }

    @Bean
    @ConditionalOnMissingBean
    public ScriptCrypto scriptCrypto() {
        return new DefaultScriptCrypto();
    }

    @Bean
    @ConditionalOnMissingBean
    public SecretProvider scriptSecretProvider(ScriptProperties properties) {
        return properties.getSecrets()::get;
    }

    @Bean
    @ConditionalOnMissingBean
    public ScriptRuntime scriptRuntime(
            BindingSource bindings,
            ArtifactSource artifacts,
            ScriptProperties properties,
            ScriptJsonFactory json,
            ScriptHttpClient http,
            ScriptCrypto crypto,
            SecretProvider secrets,
            ObjectProvider<ScriptCacheStore> cache,
            ObjectProvider<ScriptTaskWrapper> wrapper,
            ObjectProvider<ScriptListener> listeners) {
        ScriptRuntime.Builder builder =
                ScriptRuntime.builder(bindings, artifacts)
                        .json(json)
                        .http(http)
                        .crypto(crypto)
                        .secrets(secrets)
                        .classCacheSize(properties.getClassCacheSize())
                        .bindingCacheSize(properties.getBindingCacheSize());
        properties
                .getPoints()
                .forEach(
                        (name, point) ->
                                builder.pointOptions(
                                        name,
                                        new PointOptions()
                                                .timeout(point.getTimeout())
                                                .maxConcurrency(point.getMaxConcurrency())
                                                .queueCapacity(point.getQueueCapacity())
                                                .maxShare(point.getMaxShare())));
        cache.ifAvailable(builder::cache);
        wrapper.ifAvailable(builder::taskWrapper);
        listeners.orderedStream().forEach(builder::listener);
        return builder.build();
    }

    /** 将实现扩展点接口的 Bean 注册为默认实现，并预编译这些扩展点的已有绑定。 */
    @Bean
    public SmartInitializingSingleton scriptDefaultRegistrar(
            ScriptRuntime runtime, ListableBeanFactory beans) {
        return () -> {
            for (String name : beans.getBeanNamesForAnnotation(ExtensionPoint.class)) {
                // 作用域代理的目标 Bean 与代理同时存在，只注册代理
                if (ScopedProxyUtils.isScopedTarget(name)) continue;
                Object bean = beans.getBean(name);
                // 业务可能把脚本代理声明为 Bean，注册后会无限递归
                if (!ScriptRuntime.isProxy(bean)) registerDefault(runtime, bean);
            }
        };
    }

    private static void registerDefault(ScriptRuntime runtime, Object bean) {
        for (Class<?> type : ClassUtils.getAllInterfaces(bean)) {
            if (!type.isAnnotationPresent(ExtensionPoint.class)) continue;
            register(runtime, type, bean);
            runtime.preload(type);
        }
    }

    private static <T> void register(ScriptRuntime runtime, Class<T> type, Object bean) {
        runtime.registerDefault(type, type.cast(bean));
    }

    /** 引入 iminling-web 时，向脚本线程传递上下文，并在编译失败时发送错误通知。 */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass({ContextSnapshot.class, ErrorNotifier.class})
    static class WebIntegration {
        @Bean
        @ConditionalOnMissingBean
        ScriptTaskWrapper contextScriptTaskWrapper() {
            return new ScriptTaskWrapper() {
                @Override
                public <T> Callable<T> wrap(Callable<T> task) {
                    return ContextSnapshot.capture().wrap(task);
                }
            };
        }

        @Bean
        ScriptListener scriptCompileNotifier(ObjectProvider<ErrorNotifier> notifier) {
            return new CompileFailureNotifier(notifier);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(MeterRegistry.class)
    static class MetricsIntegration {
        @Bean
        ScriptListener scriptMetrics(ObjectProvider<MeterRegistry> registry) {
            return new ScriptMetrics(registry);
        }
    }
}
