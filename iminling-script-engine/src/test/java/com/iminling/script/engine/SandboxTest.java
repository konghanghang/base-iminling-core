package com.iminling.script.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.iminling.script.TestPoints;
import com.iminling.script.api.ScriptException;
import com.iminling.script.spi.ScriptArtifact;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;

class SandboxTest {
    private final List<String> failures = new ArrayList<>();
    private final ScriptCompiler compiler =
            new ScriptCompiler(100, (point, artifact, error) -> failures.add(artifact.getName()));
    private final PointDefinition strict = new PointDefinition(TestPoints.Strict.class, new PointOptions());
    private final PointDefinition lenient = new PointDefinition(TestPoints.Lenient.class, new PointOptions());

    private Object run(String source) throws Throwable {
        var script = compiler.compile(strict, new ScriptArtifact("s", "1", source));
        return ((TestPoints.Strict) script.newInstance(null)).run("input");
    }

    private static String strictBody(String body) {
        return "import com.iminling.script.TestPoints.Strict\n"
                + "class S implements Strict {\n Object run(Object input) {\n" + body + "\n}\n}";
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "System.getProperty('java.version')",
                "Runtime.getRuntime()",
                "'echo hi'.execute()",
                "['echo', 'hi'].execute()",
                "new File('/etc/hosts').text",
                "new java.io.File('/etc/hosts').exists()",
                "new URL('http://localhost').text",
                "'http://localhost'.toURL().text",
                "new Thread({ -> } as Runnable).start()",
                "Thread.start { }",
                "new Timer()",
                "new java.util.concurrent.ForkJoinPool(1)",
                "[1, 2].parallelStream().count()",
                "[1, 2].stream().parallel().count()",
                "this.getClass().getClassLoader()",
                "this.class.classLoader",
                "input.class.name",
                "input['class']",
                "[input]['class']",
                "String n = 'class'; input[n]",
                "String n = 'class'; [input][n]",
                "def x = [a: 1]; String n = 'class'; def y = input; y[n]",
                "input['metaClass'] = null",
                "[input]*.class",
                "[input].collect { it.class }",
                "input.metaClass",
                "input.properties",
                "String.class.name",
                "String.name",
                "String.classLoader",
                "String.forName('java.lang.Runtime')",
                "'java.lang.Runtime' as Class",
                "'a'.&execute",
                "def f = 'a'::execute; f()",
                "['a'].collect(String::execute)",
                "['a'].stream().map(Object::getClass).toList()",
                "java.util.function.Function<String, Object> f = Integer::getInteger; f.apply('x')",
                "input.@value",
                "input.invokeMethod('getClass', null)",
                "this.invokeMethod('run', input)",
                "String n = 'getClass'; input.\"$n\"()",
                "String n = 'class'; input.\"$n\"",
                "Eval.me('1')",
                "new GroovyShell().evaluate('1')",
                "println 'x'",
                "sleep(10)",
                "def c = { -> 1 }; c.owner",
                "def c = { -> 1 }; c.delegate = input; c()",
                "Integer.getInteger('x')",
                "Locale.setDefault(Locale.CHINA)",
                "Locale.default = Locale.CHINA",
                "[Locale.CHINA].each(Locale::setDefault)",
                "TimeZone.setDefault(null)",
                "Arrays.parallelSort(new int[]{1})",
                "Arrays.parallelSetAll(new int[]{1}, i -> i)",
                "java.util.stream.StreamSupport.stream([1].spliterator(), true).count()",
                "java.time.zone.ZoneRulesProvider.refresh()",
                "List<File> files = []; files.size()",
                "new Scanner('a')",
                "ServiceLoader.load(Runnable)",
                "com.iminling.script.engine.ScriptCompiler",
                "input.foo()"
            })
    void strictRejects(String body) {
        assertThatThrownBy(() -> run(strictBody(body)))
                .as(body)
                .isInstanceOfSatisfying(
                        ScriptException.class,
                        error -> {
                            assertThat(error.getReason())
                                    .isEqualTo(ScriptException.Reason.COMPILE);
                            // 确认被拒绝的是方法体而不是 import 等外层模板，属性赋值生成的调用报在方法声明行
                            assertThat(error.getMessage())
                                    .containsPattern("Script\\.groovy: [34]: ")
                                    .doesNotContainPattern("Script\\.groovy: [125]: ")
                                    .containsAnyOf("不允许", "方法引用只支持", "[Static type checking]");
                            if (!isPlainTypeError(body))
                                assertThat(error.getMessage()).containsAnyOf("不允许", "方法引用只支持");
                        });
    }

    /** 动态名称和不存在的成员由静态类型检查拒绝，其余用例必须命中沙箱规则。 */
    private static boolean isPlainTypeError(String body) {
        return body.contains("$n") || body.equals("input.foo()");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "@groovy.transform.CompileDynamic",
                "@groovy.transform.ASTTest(value = { throw new Error('executed') })",
                "@groovy.transform.CompileStatic(extensions = 'x.groovy')",
                "@Grab('a:b:1')",
                "@Grapes([])",
                "@Newify"
            })
    void rejectsCompileTimeAnnotations(String annotation) {
        for (PointDefinition point : List.of(strict, lenient)) {
            String type = point.getType().getSimpleName();
            String source =
                    "import com.iminling.script.TestPoints." + type + "\n" + annotation
                            + "\nclass S implements " + type
                            + " { Object run(Object input) { 1 } }";
            assertThatThrownBy(
                            () -> compiler.compile(point, new ScriptArtifact("a", "1", source)))
                    .isInstanceOf(ScriptException.class)
                    .hasMessageContaining("不允许使用注解");
        }
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "import java.io.File",
                "import java.util.concurrent.*",
                "import static java.lang.System.exit",
                "import static java.lang.Runtime.*",
                "import groovy.transform.ASTTest as Override"
            })
    void strictRejectsImports(String line) {
        assertThatThrownBy(() -> run(line + "\n" + strictBody("1")))
                .isInstanceOf(ScriptException.class)
                .hasMessageContaining("不允许导入");
    }

    @Test
    void strictRejectsMutableStaticAndDangerousSuperclass() {
        assertThatThrownBy(
                        () ->
                                run(
                                        strictBody("1")
                                                + "\nclass T { static int count = 0 }"))
                .hasMessageContaining("可变静态字段");
        assertThatThrownBy(() -> run(strictBody("1") + "\nclass T extends Thread { }"))
                .hasMessageContaining("java.lang.Thread");
    }

    /** JSON 可以把文本转换为 File、Class 等对象，因此声明中的类型也要受限。 */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "class P { File f }",
                "class P { private File f }",
                "class P { List<Class> types }",
                "class P { Map<String, List<File>> files }",
                "class P { void set(File f) { } }",
                "class P { File get() { null } }",
                "class P { P(File f) { } }"
            })
    void strictRejectsDeclaredTypes(String type) {
        assertThatThrownBy(() -> run(strictBody("1") + "\n" + type))
                .isInstanceOf(ScriptException.class)
                .hasMessageContaining("不允许使用类型");
    }

    @Test
    void lenientPointMayUseCommonMethodNames() throws Throwable {
        var point = new PointDefinition(TestPoints.Executable.class, new PointOptions());
        String source =
                "import com.iminling.script.TestPoints.Executable\n"
                        + "class S implements Executable { Object execute(Object input) { input ? execute(null) : print() }\n"
                        + " String print() { 'ok' } }";
        var script = compiler.compile(point, new ScriptArtifact("e", "1", source));
        assertThat(((TestPoints.Executable) script.newInstance(null)).execute("a")).isEqualTo("ok");
        assertThatThrownBy(
                        () ->
                                compiler.compile(
                                        point,
                                        new ScriptArtifact(
                                                "e", "2", source.replace("'ok'", "'ls'.execute()"))))
                .hasMessageContaining("execute");
    }

    @Test
    void compilerStackOverflowIsReportedAsCompileFailure() {
        String expression = "1" + " + 1".repeat(20_000);
        for (int i = 0; i < 2; i++)
            assertThatThrownBy(() -> run(strictBody(expression)))
                    .isInstanceOf(ScriptException.class);
        assertThat(failures).hasSize(1);
    }

    @Test
    void strictAllowsOrdinaryBusinessCode() throws Throwable {
        assertThat(
                        run(
                                """
                                import com.iminling.script.TestPoints.Strict
                                import java.time.LocalDate
                                import java.util.stream.Collectors

                                class S implements Strict {
                                    private static final String PREFIX = 'p-'
                                    enum Level { LOW, HIGH }
                                    static class Item { String name; int count }

                                    @Override
                                    Object run(Object input) {
                                        def items = [new Item(name: 'a', count: 2), new Item(name: 'b', count: 3)]
                                        int total = 0
                                        for (Item item : items) { total += item.count }
                                        Map<String, Object> result = [total: total]
                                        result['names'] = items.collect { it.name.toUpperCase() }.join(',')
                                        result.put('sorted', items.stream().map(i -> i.count * 2).sorted().collect(Collectors.toList()))
                                        result.refs = ['1', '2'].stream().map(Integer::valueOf).collect(Collectors.toList())
                                        result.date = LocalDate.of(2026, 1, 2).toString()
                                        result.amount = new BigDecimal('1.50').setScale(1).toPlainString()
                                        result.level = total > 4 ? Level.HIGH.name() : Level.LOW.name()
                                        result.text = "${PREFIX}${input}" as String
                                        result.part = 'abcdef'[0..2]
                                        result.bytes = new String('x'.getBytes('UTF-8'), 'UTF-8')
                                        try {
                                            throw new IllegalStateException('e')
                                        } catch (IllegalStateException e) {
                                            result.error = e.message
                                        }
                                        result.kind = switch (total) { case 5 -> 'five'; default -> 'other' }
                                        int i = 0
                                        while (i < 3) { i++ }
                                        result.loop = i
                                        int[] arr = new int[]{1, 2}
                                        result.size = arr.length
                                        def sb = new StringBuilder('ab,')
                                        sb.setLength(sb.length() - 1)
                                        result.sb = sb.toString()
                                        result.day = LocalDate.of(1970, 1, 2).getLong(java.time.temporal.ChronoField.EPOCH_DAY)
                                        Map<String, Object> json = [:]
                                        json.put('class', 'vip')
                                        result.cls = json['class']
                                        return result.toString()
                                    }
                                }
                                """))
                .isEqualTo(
                        "{total=5, names=A,B, sorted=[4, 6], refs=[1, 2], date=2026-01-02, amount=1.5,"
                                + " level=HIGH, text=p-input, part=abc, bytes=x, error=e, kind=five, loop=3, size=2,"
                                + " sb=ab, day=1, cls=vip}");
    }

    @Test
    void lenientAllowsDynamicCodeButRejectsDeniedTypes() throws Throwable {
        String head =
                "import com.iminling.script.TestPoints.Lenient\nclass S implements Lenient { Object run(Object input) { ";
        var script =
                compiler.compile(
                        lenient,
                        new ScriptArtifact("d", "1", head + "def x = input; x.length() + 1 } }"));
        assertThat(((TestPoints.Lenient) script.newInstance(null)).run("abc")).isEqualTo(4);
        for (String body :
                List.of(
                        "System.exit(0)",
                        "new File('a')",
                        "'ls'.execute()",
                        "Thread.start { }",
                        "input.getClass()",
                        "new java.util.concurrent.ForkJoinPool()"))
            assertThatThrownBy(
                            () ->
                                    compiler.compile(
                                            lenient,
                                            new ScriptArtifact("d", "2", head + body + " } }")))
                    .as(body)
                    .isInstanceOf(ScriptException.class);
    }

    @Test
    void requiresSingleImplementationAndCachesResults() throws Throwable {
        assertThatThrownBy(() -> run("class A { }")).hasMessageContaining("实际 0 个");
        assertThatThrownBy(() -> run("int a = 1")).isInstanceOf(ScriptException.class);

        failures.clear();
        for (int i = 0; i < 3; i++)
            assertThatThrownBy(() -> run(strictBody("missing()"))).isInstanceOf(ScriptException.class);
        assertThat(failures).hasSize(1);

        var artifact = new ScriptArtifact("s", "1", strictBody("1"));
        assertThat(compiler.compile(strict, artifact)).isSameAs(compiler.compile(strict, artifact));
    }
}
