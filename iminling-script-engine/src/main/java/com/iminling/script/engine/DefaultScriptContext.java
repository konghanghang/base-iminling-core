package com.iminling.script.engine;

import com.iminling.script.api.*;
import com.iminling.script.spi.ScriptCacheStore;

import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.Objects;

/** 单次调用的上下文，按扩展点声明和绑定内容限制能力。 */
final class DefaultScriptContext implements ScriptContext {
    private final PointDefinition point;
    private final LoadedScript script;
    private final ScriptServices services;
    private final long deadline;

    /**
     * @param deadline 本次调用的截止时间，取自 System.nanoTime()
     */
    DefaultScriptContext(
            PointDefinition point, LoadedScript script, ScriptServices services, long deadline) {
        this.point = point;
        this.script = script;
        this.services = services;
        this.deadline = deadline;
    }

    @Override
    public <T> T params(Class<T> type) {
        String params = script.binding().getParams();
        return json().read(params == null || params.isBlank() ? "{}" : params, type);
    }

    @Override
    public String secret(String name) {
        require(Capability.SECRETS, services.secrets());
        if (!script.binding().getSecrets().contains(name))
            throw new IllegalStateException("绑定未声明密钥 " + name);
        String value = services.secrets().get(name);
        if (value == null) throw new IllegalStateException("密钥不存在: " + name);
        return value;
    }

    @Override
    public ScriptHttp http() {
        require(Capability.HTTP, services.http());
        return new RestrictedHttp(
                services.http(), script.binding().getAllowedHosts(), this::json, deadline);
    }

    @Override
    public ScriptCrypto crypto() {
        require(Capability.CRYPTO, services.crypto());
        return services.crypto();
    }

    @Override
    public ScriptCache cache() {
        require(Capability.CACHE, services.cache());
        return new PrefixedCache(services.cache(), script.cachePrefix());
    }

    @Override
    public ScriptJson json() {
        if (script.json() == null) throw new IllegalStateException("宿主未提供 JSON 能力");
        return script.json();
    }

    @Override
    public Clock clock() {
        return services.clock();
    }

    @Override
    public ScriptLog log() {
        return new MaskingScriptLog(
                point.getName(),
                script.artifact().getName() + ":" + script.artifact().getVersion());
    }

    private void require(Capability capability, Object service) {
        if (!Arrays.asList(point.getSettings().capabilities()).contains(capability))
            throw new IllegalStateException(
                    "扩展点 " + point.getName() + " 未声明能力 " + capability);
        if (service == null) throw new IllegalStateException("宿主未提供能力 " + capability);
    }

    private record PrefixedCache(ScriptCacheStore store, String prefix) implements ScriptCache {
        @Override
        public String get(String key) {
            return store.get(prefix + key);
        }

        @Override
        public void put(String key, String value, Duration ttl) {
            Objects.requireNonNull(value, "value");
            if (ttl.isNegative() || ttl.isZero())
                throw new IllegalArgumentException("缓存过期时间必须大于 0");
            store.put(prefix + key, value, ttl);
        }

        @Override
        public void remove(String key) {
            store.remove(prefix + key);
        }
    }
}
