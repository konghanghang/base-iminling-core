package com.iminling.script.autoconfigure;

import com.iminling.script.api.ScriptException;
import com.iminling.script.spi.ScriptArtifact;
import com.iminling.script.spi.ScriptListener;

import io.micrometer.core.instrument.MeterRegistry;

import org.springframework.beans.factory.ObjectProvider;

import java.time.Duration;
import java.util.Locale;

/** 记录脚本调用次数与耗时，outcome 为 success 或失败原因。 */
class ScriptMetrics implements ScriptListener {
    private final ObjectProvider<MeterRegistry> registry;

    ScriptMetrics(ObjectProvider<MeterRegistry> registry) {
        this.registry = registry;
    }

    @Override
    public void onInvocation(
            String point, ScriptArtifact artifact, ScriptException.Reason reason, Duration elapsed) {
        String outcome = reason == null ? "success" : reason.name().toLowerCase(Locale.ROOT);
        registry.ifAvailable(
                meters ->
                        meters.timer(
                                        "script.invocation",
                                        "point",
                                        point,
                                        "artifact",
                                        artifact.getName(),
                                        "version",
                                        artifact.getVersion(),
                                        "outcome",
                                        outcome)
                                .record(elapsed));
    }
}
