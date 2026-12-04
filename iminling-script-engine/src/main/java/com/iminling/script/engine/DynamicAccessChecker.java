package com.iminling.script.engine;

import groovy.lang.GroovyRuntimeException;

import groovyjarjarasm.asm.*;

import org.codehaus.groovy.control.BytecodeProcessor;

/**
 * 检查 STRICT 脚本生成的字节码，拒绝 obj[name] 形式的按名称反射读取。
 *
 * <p>下标访问不触发静态类型检查扩展，只有在字节码中才能确定最终调用的方法；Map 和 List 的下标不受影响。
 */
final class DynamicAccessChecker implements BytecodeProcessor {
    private static final String OWNER = "org/codehaus/groovy/runtime/DefaultGroovyMethods";

    @Override
    public byte[] processBytecode(String name, byte[] original) {
        new ClassReader(original).accept(new ClassChecker(), ClassReader.SKIP_FRAMES);
        return original;
    }

    private static boolean isPropertyAccess(String owner, String name, String descriptor) {
        return owner.equals(OWNER)
                && name.equals("getAt")
                && (descriptor.startsWith("(Ljava/lang/Object;Ljava/lang/String;)")
                        || descriptor.startsWith("(Ljava/util/Collection;Ljava/lang/String;)"));
    }

    private static final class ClassChecker extends ClassVisitor {
        private ClassChecker() {
            super(Opcodes.ASM9);
        }

        @Override
        public MethodVisitor visitMethod(
                int access, String name, String descriptor, String signature, String[] exceptions) {
            return new MethodChecker();
        }
    }

    private static final class MethodChecker extends MethodVisitor {
        private int line;

        private MethodChecker() {
            super(Opcodes.ASM9);
        }

        @Override
        public void visitLineNumber(int line, Label start) {
            this.line = line;
        }

        @Override
        public void visitMethodInsn(
                int opcode, String owner, String name, String descriptor, boolean isInterface) {
            if (isPropertyAccess(owner, name, descriptor))
                throw new GroovyRuntimeException(
                        "Script.groovy: " + line + ": 不允许用下标按名称读取对象属性");
        }
    }
}
