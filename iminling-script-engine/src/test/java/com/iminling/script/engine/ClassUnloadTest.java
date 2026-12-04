package com.iminling.script.engine;

import static org.assertj.core.api.Assertions.assertThat;

import com.iminling.script.TestPoints.Strict;
import com.iminling.script.api.Scope;
import com.iminling.script.spi.*;

import org.junit.jupiter.api.Test;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** 反复发布新版本后，旧版本的类应能被回收。 */
class ClassUnloadTest {
    @Test
    void replacedVersionsAreUnloaded() throws Exception {
        AtomicInteger version = new AtomicInteger();
        List<WeakReference<Class<?>>> classes = new ArrayList<>();
        try (ScriptRuntime runtime =
                ScriptRuntime.builder(
                                (point, scope) -> new ScriptBinding("s", "" + version.get()),
                                (name, v) ->
                                        new ScriptArtifact(
                                                name,
                                                v,
                                                "import com.iminling.script.TestPoints.Strict\n"
                                                        + "class S implements Strict { Object run(Object input) {"
                                                        + " [1, 2].collect { it + " + v + " }; return this } }"))
                        .classCacheSize(5)
                        .build()) {
            Strict point = runtime.get(Strict.class, Scope.of("company", 1));
            for (int i = 0; i < 300; i++) {
                version.set(i);
                runtime.refresh();
                classes.add(new WeakReference<>(point.run("").getClass()));
            }
            long alive = classes.size();
            for (int i = 0; i < 50 && alive > 20; i++) {
                System.gc();
                Thread.sleep(50);
                alive = classes.stream().filter(ref -> ref.get() != null).count();
            }
            assertThat(alive).isLessThanOrEqualTo(20);
        }
    }
}
