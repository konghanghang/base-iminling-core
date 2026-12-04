package com.iminling.script.engine;

import com.iminling.script.api.ScriptContext;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;

/** 已编译的脚本类，每次调用创建新实例。 */
final class CompiledScript {
    private final Constructor<?> constructor;

    CompiledScript(Class<?> type) throws NoSuchMethodException {
        this.constructor = findConstructor(type);
    }

    private static Constructor<?> findConstructor(Class<?> type) throws NoSuchMethodException {
        for (Constructor<?> constructor : type.getConstructors())
            if (constructor.getParameterCount() == 1
                    && constructor.getParameterTypes()[0] == ScriptContext.class)
                return constructor;
        return type.getConstructor();
    }

    static boolean isCandidate(Class<?> type, Class<?> point) {
        return point.isAssignableFrom(type)
                && !Modifier.isAbstract(type.getModifiers())
                && !type.isInterface();
    }

    Object newInstance(ScriptContext context) throws Throwable {
        try {
            return constructor.getParameterCount() == 0
                    ? constructor.newInstance()
                    : constructor.newInstance(context);
        } catch (InvocationTargetException error) {
            throw error.getCause();
        }
    }

    Class<?> getType() {
        return constructor.getDeclaringClass();
    }
}
