package com.iminling.script.engine;

import org.codehaus.groovy.ast.*;
import org.codehaus.groovy.ast.expr.Expression;
import org.codehaus.groovy.syntax.SyntaxException;
import org.codehaus.groovy.transform.stc.AbstractTypeCheckingExtension;
import org.codehaus.groovy.transform.stc.ExtensionMethodNode;
import org.codehaus.groovy.transform.stc.StaticTypeCheckingVisitor;

import java.util.Set;

/** 按静态编译最终选中的方法检查声明类，覆盖推导类型和 Groovy 扩展方法。 */
public final class StrictTypeChecker extends AbstractTypeCheckingExtension {
    private static final Set<String> INTERRUPT_CHECKS =
            Set.of("java.lang.Thread", "java.lang.InterruptedException");

    public StrictTypeChecker(StaticTypeCheckingVisitor visitor) {
        super(visitor);
    }

    @Override
    public void onMethodSelection(Expression expression, MethodNode target) {
        MethodNode method =
                target instanceof ExtensionMethodNode extension
                        ? extension.getExtensionMethodNode()
                        : target;
        ClassNode owner = method.getDeclaringClass();
        // @ThreadInterrupt 生成的中断检查没有源码位置
        if (expression.getLineNumber() <= 0 && INTERRUPT_CHECKS.contains(owner.getName())) return;
        SandboxPolicy policy =
                ((SandboxConfiguration) context.getSource().getConfiguration()).getPolicy();
        if (!policy.allowsMethod(owner, method.getName()))
            reject("不允许调用 " + owner.getName() + "." + method.getName(), expression);
    }

    // addStaticTypeError 会忽略没有源码位置的节点，例如属性赋值转换成的 setter 调用
    private void reject(String message, ASTNode node) {
        if (node.getLineNumber() <= 0) node = enclosingNode();
        // 外层方法也没有源码位置时是编译器生成的方法，例如枚举和 Map 构造方法
        if (node.getLineNumber() <= 0) return;
        context.getSource()
                .addError(
                        new SyntaxException(
                                message, node.getLineNumber(), node.getColumnNumber()));
    }

    private ASTNode enclosingNode() {
        if (context.getEnclosingBinaryExpression() != null)
            return context.getEnclosingBinaryExpression();
        return context.getEnclosingMethod() != null
                ? context.getEnclosingMethod()
                : context.getEnclosingClassNode();
    }
}
