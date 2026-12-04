package com.iminling.script.engine;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.iminling.script.api.Scope;
import com.iminling.script.api.ScriptException;
import com.iminling.script.api.ScriptException.Reason;
import com.iminling.script.spi.*;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

/** 按范围回退查找绑定并缓存结果（包括没有绑定），缓存内容只在刷新时更新。 */
final class BindingResolver {
    private static final Logger LOG = LoggerFactory.getLogger(BindingResolver.class);
    private final BindingSource bindings;
    private final ArtifactSource artifacts;
    private final ScriptCompiler compiler;
    private final ScriptJsonFactory json;
    private final Cache<Key, Entry> cache;
    private final AtomicLong refreshes = new AtomicLong();

    BindingResolver(
            BindingSource bindings,
            ArtifactSource artifacts,
            ScriptCompiler compiler,
            ScriptJsonFactory json,
            int cacheSize) {
        this.bindings = bindings;
        this.artifacts = artifacts;
        this.compiler = compiler;
        this.json = json;
        this.cache = Caffeine.newBuilder().maximumSize(cacheSize).build();
    }

    /** 没有匹配的绑定时返回 null；最具体的绑定加载失败时抛出异常，不回退到更宽泛的范围。 */
    LoadedScript resolve(PointDefinition point, Scope scope) {
        for (Map<String, String> level : point.levels(scope)) {
            Entry entry = get(new Key(point, level));
            // 缓存的异常被多个线程共用，每次抛出新对象
            if (entry.error != null)
                throw new ScriptException(
                        entry.error.getReason(), entry.error.getMessage(), entry.error);
            if (entry.script != null) return entry.script;
        }
        return null;
    }

    // 读取存储和编译不放在缓存计算中，避免慢加载阻塞其他范围；并发首次加载可能重复读取，编译仍只执行一次
    private Entry get(Key key) {
        Entry cached = cache.getIfPresent(key);
        if (cached != null) return cached;
        long before = refreshes.get();
        Entry loaded = load(key);
        Entry existing = cache.asMap().putIfAbsent(key, loaded);
        Entry current = existing == null ? loaded : existing;
        // 加载期间发生过刷新时，刷新看不到本条目，需要按最新绑定再核对一次
        return refreshes.get() == before ? current : refreshEntry(key, current);
    }

    void preload(PointDefinition point) {
        try {
            for (Map<String, String> level : bindings.scopes(point.getName())) {
                Entry entry = get(new Key(point, level));
                if (entry.error != null)
                    LOG.warn("脚本预加载失败, 扩展点:{}, 范围:{}", point.getName(), level, entry.error);
            }
        } catch (Exception error) {
            LOG.warn("脚本预加载失败, 扩展点:{}", point.getName(), error);
        }
    }

    /**
     * @param point 为 null 时刷新全部扩展点
     */
    synchronized void refresh(String point) {
        refreshes.incrementAndGet();
        cache.asMap()
                .forEach(
                        (key, current) -> {
                            if (point == null || point.equals(key.point.getName()))
                                refreshEntry(key, current);
                        });
    }

    private synchronized Entry refreshEntry(Key key, Entry current) {
        try {
            ScriptBinding binding = bindings.find(key.point.getName(), key.scope);
            if (current.error == null && Objects.equals(binding, current.binding))
                return current;
            Entry updated = load(key, binding);
            if (updated.error != null && current.script != null) {
                LOG.warn(
                        "脚本刷新失败, 继续使用 {}:{}, 扩展点:{}, 范围:{}, 原因:{}",
                        current.script.artifact().getName(),
                        current.script.artifact().getVersion(),
                        key.point.getName(),
                        key.scope,
                        updated.error.getMessage());
                return current;
            }
            cache.asMap().replace(key, current, updated);
            return updated;
        } catch (Exception error) {
            restoreInterrupt(error);
            LOG.warn("脚本绑定刷新失败, 扩展点:{}, 范围:{}", key.point.getName(), key.scope, error);
            return current;
        }
    }

    private static void restoreInterrupt(Exception error) {
        if (error instanceof InterruptedException) Thread.currentThread().interrupt();
    }

    // 读取存储失败时抛出异常，结果不进入缓存，下次调用重新读取
    private Entry load(Key key) {
        try {
            return load(key, bindings.find(key.point.getName(), key.scope));
        } catch (ScriptException error) {
            throw error;
        } catch (Exception error) {
            restoreInterrupt(error);
            throw new ScriptException(
                    error instanceof InterruptedException ? Reason.INTERRUPTED : Reason.LOAD,
                    "读取扩展点 " + key.point.getName() + " 的脚本失败", error);
        }
    }

    private Entry load(Key key, ScriptBinding binding) throws Exception {
        if (binding == null) return new Entry(null, null, null);
        ScriptArtifact artifact =
                artifacts.get(binding.getArtifactName(), binding.getArtifactVersion());
        if (artifact == null)
            return new Entry(
                    binding,
                    null,
                    new ScriptException(
                            Reason.LOAD,
                            "脚本制品不存在: " + binding.getArtifactName() + ":"
                                    + binding.getArtifactVersion()));
        try {
            var script =
                    new LoadedScript(
                            binding,
                            artifact,
                            compiler.compile(key.point, artifact),
                            json.create(),
                            key.point.getName() + key.scope + ":");
            return new Entry(binding, script, null);
        } catch (ScriptException error) {
            return new Entry(binding, null, error);
        }
    }

    private record Key(PointDefinition point, Map<String, String> scope) {}

    private record Entry(ScriptBinding binding, LoadedScript script, ScriptException error) {}
}
