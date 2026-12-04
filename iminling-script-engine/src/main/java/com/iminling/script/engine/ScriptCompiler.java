package com.iminling.script.engine;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.iminling.script.api.ScriptException;
import com.iminling.script.spi.ScriptArtifact;

import groovy.lang.GroovyClassLoader;
import groovy.lang.GroovyCodeSource;
import groovy.lang.Script;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 按扩展点和内容摘要编译并缓存脚本，编译失败同样缓存，避免每次调用重复编译。
 *
 * <p>每个制品使用独立的 ClassLoader，缓存与绑定都不再引用后由 GC 卸载。
 */
final class ScriptCompiler {
    private final Cache<Key, Result> cache;
    private final FailureHandler onFailure;

    ScriptCompiler(int cacheSize, FailureHandler onFailure) {
        this.cache = Caffeine.newBuilder().maximumSize(cacheSize).build();
        this.onFailure = onFailure;
    }

    CompiledScript compile(PointDefinition point, ScriptArtifact artifact) {
        Result result =
                cache.get(
                        new Key(point.getType(), artifact.getSha256()),
                        key -> doCompile(point, artifact));
        if (result.error != null) {
            // 在缓存计算之外通知，避免通知耗时阻塞其他脚本加载
            if (result.notified.compareAndSet(false, true))
                onFailure.accept(point.getName(), artifact, result.error);
            throw result.error;
        }
        return result.script;
    }

    private static Result doCompile(PointDefinition point, ScriptArtifact artifact) {
        try {
            return new Result(parse(point, artifact), null, null);
        } catch (Exception | LinkageError | AssertionError | StackOverflowError error) {
            // 非法或嵌套过深的源码会让 Groovy 编译器抛出 GroovyBugError（AssertionError）或栈溢出
            var failure =
                    new ScriptException(
                            ScriptException.Reason.COMPILE,
                            "脚本 " + artifact.getName() + ":" + artifact.getVersion()
                                    + " 编译失败: " + error.getMessage(),
                            error);
            return new Result(null, failure, new AtomicBoolean());
        }
    }

    private static CompiledScript parse(PointDefinition point, ScriptArtifact artifact)
            throws ReflectiveOperationException {
        var loader =
                new GroovyClassLoader(point.getType().getClassLoader(), point.getCompilerConfig());
        // 不从 classpath 查找并编译其他 groovy 源文件
        loader.setResourceLoader(name -> null);
        var source =
                new GroovyCodeSource(artifact.getSource(), "Script.groovy", "/iminling/script");
        source.setCachable(false);
        loader.parseClass(source);
        Class<?>[] types = loader.getLoadedClasses();
        if (Arrays.stream(types).anyMatch(Script.class::isAssignableFrom))
            throw new ClassNotFoundException("脚本只能包含类定义，不能有类外语句");
        List<Class<?>> candidates =
                Arrays.stream(types)
                        .filter(type -> CompiledScript.isCandidate(type, point.getType()))
                        .toList();
        if (candidates.size() != 1)
            throw new ClassNotFoundException(
                    "脚本必须有且只有一个 " + point.getType().getName() + " 实现类，实际 "
                            + candidates.size() + " 个");
        return new CompiledScript(candidates.get(0));
    }

    @FunctionalInterface
    interface FailureHandler {
        void accept(String point, ScriptArtifact artifact, ScriptException error);
    }

    private record Key(Class<?> point, String sha256) {}

    private record Result(CompiledScript script, ScriptException error, AtomicBoolean notified) {}
}
