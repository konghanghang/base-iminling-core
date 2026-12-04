package com.iminling.script.engine;

import com.iminling.script.api.*;

import org.codehaus.groovy.ast.ClassNode;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.*;

/** 一个扩展点的脚本可访问类型与方法；STRICT 使用白名单，LENIENT 使用禁用清单。 */
final class SandboxPolicy {
    private static final Set<String> LANG =
            Set.of(
                    "Object", "String", "CharSequence", "Character", "Byte", "Short", "Integer",
                    "Long", "Float", "Double", "Number", "Boolean", "Void", "Math", "StrictMath",
                    "StringBuilder", "StringBuffer", "AbstractStringBuilder", "Iterable", "Comparable", "Runnable", "Enum",
                    "Override", "Deprecated", "SuppressWarnings", "FunctionalInterface",
                    "AutoCloseable", "Throwable", "Exception", "RuntimeException",
                    "IllegalArgumentException", "IllegalStateException", "NullPointerException",
                    "ArithmeticException", "NumberFormatException", "IndexOutOfBoundsException",
                    "UnsupportedOperationException", "ClassCastException");

    private static final Set<String> PACKAGES =
            Set.of(
                    "java.util", "java.util.function", "java.util.stream", "java.util.regex",
                    "java.time", "java.time.format", "java.time.temporal", "java.time.chrono",
                    "java.time.zone", "java.math", "com.iminling.script.api");

    private static final Set<String> TYPES =
            Set.of(
                    "java.nio.charset.Charset",
                    "java.nio.charset.StandardCharsets",
                    "groovy.lang.Closure",
                    "groovy.lang.GString",
                    "groovy.lang.Range",
                    "groovy.lang.IntRange",
                    "groovy.lang.ObjectRange",
                    "org.codehaus.groovy.runtime.DefaultGroovyMethods",
                    "org.codehaus.groovy.runtime.StringGroovyMethods",
                    "org.codehaus.groovy.runtime.StreamGroovyMethods");

    /** 白名单包中涉及线程、文件、类加载或全局状态的类型。 */
    private static final Set<String> EXCLUDED =
            Set.of(
                    "java.util.Timer", "java.util.TimerTask", "java.util.ServiceLoader",
                    "java.util.ResourceBundle", "java.util.Scanner", "java.util.Formatter",
                    "java.util.Properties", "java.util.PropertyResourceBundle",
                    "java.util.ListResourceBundle", "java.util.stream.StreamSupport",
                    "java.time.zone.ZoneRulesProvider");

    private static final List<String> DENIED_PREFIXES =
            List.of(
                    "java.io.", "java.nio.file.", "java.nio.channels.", "java.net.", "java.sql.",
                    "java.lang.reflect.", "java.lang.invoke.", "java.lang.ref.", "java.rmi.",
                    "java.util.concurrent.", "java.util.jar.", "java.util.zip.", "java.util.prefs.",
                    "java.util.logging.", "javax.", "jakarta.", "sun.", "jdk.", "com.sun.",
                    "groovy.", "org.codehaus.groovy.", "org.apache.groovy.", "org.springframework.",
                    "com.iminling.script.engine.", "com.iminling.script.spi.");

    private static final Set<String> DENIED_TYPES =
            Set.of(
                    "java.lang.System", "java.lang.Runtime", "java.lang.Process",
                    "java.lang.ProcessBuilder", "java.lang.ProcessHandle", "java.lang.Thread",
                    "java.lang.ThreadGroup", "java.lang.ThreadLocal",
                    "java.lang.InheritableThreadLocal", "java.lang.Class", "java.lang.ClassLoader",
                    "java.lang.Module", "java.lang.ModuleLayer", "java.lang.StackWalker");

    /** 反射与元编程入口，任何类型上都禁止。 */
    private static final Set<String> REFLECTIVE =
            Set.of(
                    "getClass", "class", "getMetaClass", "setMetaClass", "metaClass", "invokeMethod",
                    "getProperty", "setProperty", "methodMissing", "propertyMissing", "finalize");

    /** JDK 与 Groovy 类型上涉及进程、线程、全局状态和动态分派的方法；STRICT 下宿主和脚本自己的同名方法不受限。 */
    private static final Set<String> RESTRICTED =
            Set.of(
                    "getProperties", "getMetaPropertyValues", "mixin", "use", "respondsTo",
                    "hasProperty", "dump", "inspect", "print", "println", "printf", "sleep",
                    "addShutdownHook", "execute", "evaluate", "parallel", "parallelStream", "wait",
                    "notify", "notifyAll", "getOwner", "getDelegate", "setDelegate",
                    "setResolveStrategy", "getThisObject", "rehydrate", "dehydrate", "getInteger",
                    "getBoolean", "setDefault", "newInstance", "parallelSort",
                    "parallelSetAll", "parallelPrefix");

    private final Sandbox mode;
    private final Set<String> hostTypes = new HashSet<>();
    private final Set<String> hostPackages;
    private final Set<String> signatureTypes = new HashSet<>();

    SandboxPolicy(Class<?> point, ExtensionPoint definition) {
        this.mode = definition.sandbox();
        this.hostPackages = Set.of(definition.allowedPackages());
        hostTypes.add(point.getName());
        for (Method method : point.getMethods()) {
            addHostType(method.getReturnType());
            for (Parameter parameter : method.getParameters()) addHostType(parameter.getType());
        }
    }

    // 接口签名中的 JDK 类型仍受默认规则约束，只放行宿主自己的类型
    private void addHostType(Class<?> type) {
        while (type.isArray()) type = type.getComponentType();
        signatureTypes.add(type.getName());
        if (type.isPrimitive() || isDenied(type.getName()) || type.getName().startsWith("java."))
            return;
        hostTypes.add(type.getName());
    }

    boolean isStrict() {
        return mode == Sandbox.STRICT;
    }

    boolean allowsType(ClassNode type) {
        while (type.isArray()) type = type.getComponentType();
        if (type.isPrimaryClassNode() || type.isGenericsPlaceHolder()) return true;
        if (org.codehaus.groovy.ast.ClassHelper.isPrimitiveType(type)) return true;
        return allowsType(type.getName());
    }

    boolean allowsType(String name) {
        if (isHostType(name)) return true;
        if (!isStrict()) return !isDenied(name);
        if (EXCLUDED.contains(name)) return false;
        if (name.startsWith("java.lang.")) return LANG.contains(name.substring(10));
        return TYPES.contains(name) || PACKAGES.contains(packageOf(name));
    }

    /** 方法参数和返回类型；实现接口方法时必须能写出其签名中的类型，即使不能调用该类型的方法。 */
    boolean allowsSignatureType(ClassNode type) {
        while (type.isArray()) type = type.getComponentType();
        return signatureTypes.contains(type.getName()) || allowsType(type);
    }

    /** import 在类型解析前以点号书写嵌套类，白名单模式下依次尝试还原为二进制名称。 */
    boolean allowsImport(String name) {
        if (allowsType(name)) return true;
        if (!isStrict()) return false;
        for (int index = name.lastIndexOf('.'); index > 0; index = name.lastIndexOf('.', index)) {
            name = name.substring(0, index) + '$' + name.substring(index + 1);
            if (allowsType(name)) return true;
        }
        return false;
    }

    boolean allowsPackage(String name) {
        if (hostPackages.contains(name)) return true;
        return isStrict() ? PACKAGES.contains(name) : !isDenied(name + ".Any");
    }

    static boolean isReflective(String name) {
        return REFLECTIVE.contains(name);
    }

    /** 只知道名称时的检查；LENIENT 没有静态类型，受限方法也按名称拦截。 */
    boolean allowsName(String name) {
        return !REFLECTIVE.contains(name) && (isStrict() || !RESTRICTED.contains(name));
    }

    boolean allowsMethod(ClassNode owner, String name) {
        if (!allowsType(owner) || REFLECTIVE.contains(name)) return false;
        // Long.getLong 读取系统属性，日期类型的同名方法不受影响
        if (name.equals("getLong") && owner.getName().equals("java.lang.Long")) return false;
        return owner.isPrimaryClassNode() || isHostType(owner.getName()) || !RESTRICTED.contains(name);
    }

    private boolean isHostType(String name) {
        return hostTypes.contains(name) || hostPackages.contains(packageOf(name));
    }

    private static boolean isDenied(String name) {
        return DENIED_TYPES.contains(name)
                || EXCLUDED.contains(name)
                || !TYPES.contains(name) && DENIED_PREFIXES.stream().anyMatch(name::startsWith);
    }

    private static String packageOf(String name) {
        int index = name.lastIndexOf('.');
        return index < 0 ? "" : name.substring(0, index);
    }
}
