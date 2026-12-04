package com.iminling.script.engine;

import org.codehaus.groovy.ast.*;
import org.codehaus.groovy.classgen.GeneratorContext;
import org.codehaus.groovy.control.CompilePhase;
import org.codehaus.groovy.control.SourceUnit;
import org.codehaus.groovy.control.customizers.CompilationCustomizer;
import org.codehaus.groovy.syntax.SyntaxException;

import java.util.Set;

/** 在类型解析前检查 import 和注解，防止注解触发编译期代码执行。 */
final class DeclarationChecker extends CompilationCustomizer {
    private static final Set<String> ANNOTATIONS =
            Set.of("Override", "Deprecated", "SuppressWarnings", "FunctionalInterface");

    private final SandboxPolicy policy;

    DeclarationChecker(SandboxPolicy policy) {
        super(CompilePhase.CONVERSION);
        this.policy = policy;
    }

    @Override
    public void call(SourceUnit source, GeneratorContext context, ClassNode type) {
        ModuleNode module = source.getAST();
        for (ImportNode node : module.getImports()) checkImport(source, node);
        for (ImportNode node : module.getStaticImports().values()) checkImport(source, node);
        for (ImportNode node : module.getStaticStarImports().values()) checkImport(source, node);
        for (ImportNode node : module.getStarImports()) {
            String name = node.getPackageName();
            checkAnnotations(source, node);
            if (!policy.allowsPackage(name.substring(0, name.length() - 1)))
                error(source, node, "不允许导入 " + name + "*");
        }
        if (module.getPackage() != null) checkAnnotations(source, module.getPackage());
        new AnnotationVisitor(source).visitClass(type);
    }

    private void checkImport(SourceUnit source, ImportNode node) {
        checkAnnotations(source, node);
        if (!policy.allowsImport(node.getClassName()))
            error(source, node, "不允许导入 " + node.getClassName());
        if (node.getAlias() != null && ANNOTATIONS.contains(node.getAlias()))
            error(source, node, "不允许使用别名 " + node.getAlias());
        if (node.getFieldName() != null && !policy.allowsName(node.getFieldName()))
            error(source, node, "不允许导入方法 " + node.getFieldName());
    }

    private static void checkAnnotations(SourceUnit source, AnnotatedNode node) {
        for (AnnotationNode annotation : node.getAnnotations()) {
            String name = annotation.getClassNode().getName();
            String simple = name.startsWith("java.lang.") ? name.substring(10) : name;
            // 编译器生成的注解没有源码位置
            if (annotation.getLineNumber() > 0 && !ANNOTATIONS.contains(simple))
                error(source, annotation, "不允许使用注解 " + name);
        }
    }

    private static void error(SourceUnit source, ASTNode node, String message) {
        source.addError(
                new SyntaxException(message, node.getLineNumber(), node.getColumnNumber()));
    }

    private static final class AnnotationVisitor extends ClassCodeVisitorSupport {
        private final SourceUnit source;

        private AnnotationVisitor(SourceUnit source) {
            this.source = source;
        }

        @Override
        protected SourceUnit getSourceUnit() {
            return source;
        }

        @Override
        public void visitAnnotations(AnnotatedNode node) {
            checkAnnotations(source, node);
        }
    }
}
