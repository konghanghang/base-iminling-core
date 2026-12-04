package com.iminling.script.engine;

import groovy.transform.CompileStatic;
import groovy.transform.ThreadInterrupt;

import org.codehaus.groovy.control.CompilerConfiguration;
import org.codehaus.groovy.control.customizers.ASTTransformationCustomizer;

import java.util.*;

/** 一个扩展点的编译配置，{@link StrictTypeChecker} 由 Groovy 按类名创建，通过本对象取得规则。 */
final class SandboxConfiguration extends CompilerConfiguration {
    private final SandboxPolicy policy;

    SandboxConfiguration(SandboxPolicy policy) {
        this.policy = policy;
        // @Grab 在类型解析前就会下载依赖，只能关闭对应的全局转换
        setDisabledGlobalASTTransformations(
                Set.of("groovy.grape.GrabAnnotationTransformation"));
        addCompilationCustomizers(
                new DeclarationChecker(policy),
                new UsageChecker(policy),
                new ASTTransformationCustomizer(ThreadInterrupt.class));
        if (policy.isStrict()) {
            setBytecodePostprocessor(new DynamicAccessChecker());
            addCompilationCustomizers(
                    new ASTTransformationCustomizer(
                            Map.of("extensions", List.of(StrictTypeChecker.class.getName())),
                            CompileStatic.class));
        }
    }

    SandboxPolicy getPolicy() {
        return policy;
    }
}
