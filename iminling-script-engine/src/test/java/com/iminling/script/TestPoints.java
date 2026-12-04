package com.iminling.script;

import com.iminling.script.api.*;

import java.util.List;
import java.util.Map;

/** 测试用扩展点。 */
public final class TestPoints {
    private TestPoints() {}

    @ExtensionPoint(name = "test.strict", scopes = {"task", "company"})
    public interface Strict {
        Object run(Object input);
    }

    @ExtensionPoint(name = "test.lenient", sandbox = Sandbox.LENIENT)
    public interface Lenient {
        Object run(Object input);
    }

    @ExtensionPoint(name = "test.executable", sandbox = Sandbox.LENIENT)
    public interface Executable {
        Object execute(Object input);
    }

    @ExtensionPoint(
            name = "test.default",
            timeout = "300ms",
            failure = FailurePolicy.USE_DEFAULT,
            maxConcurrency = 1,
            queueCapacity = 0)
    public interface WithDefault {
        String run(String input);
    }

    @ExtensionPoint(
            name = "test.isolated",
            scopes = {"api", "customer"},
            isolateBy = "customer",
            maxConcurrency = 1)
    public interface Isolated {
        String first(String input);

        default String second(String input) {
            return "default";
        }
    }

    @ExtensionPoint(name = "test.skip", timeout = "300ms", failure = FailurePolicy.SKIP)
    public interface Skipping {
        List<String> list();

        Map<String, String> map();

        int number();

        String text();
    }

    @ExtensionPoint(
            name = "test.capable",
            timeout = "5s",
            scopes = {"company"},
            capabilities = {Capability.HTTP, Capability.SECRETS, Capability.CACHE})
    public interface Capable {
        String run(String input);
    }
}
