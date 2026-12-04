package com.iminling.script.engine;

import org.codehaus.groovy.ast.*;
import org.codehaus.groovy.ast.expr.*;
import org.codehaus.groovy.classgen.GeneratorContext;
import org.codehaus.groovy.control.CompilePhase;
import org.codehaus.groovy.control.SourceUnit;
import org.codehaus.groovy.control.customizers.CompilationCustomizer;
import org.codehaus.groovy.syntax.Types;

/** 类型解析后检查源码中直接出现的类型、方法名和静态字段；表达式推导出的类型由 {@link StrictTypeChecker} 检查。 */
final class UsageChecker extends CompilationCustomizer {
    private final SandboxPolicy policy;

    UsageChecker(SandboxPolicy policy) {
        super(CompilePhase.CANONICALIZATION);
        this.policy = policy;
    }

    @Override
    public void call(SourceUnit source, GeneratorContext context, ClassNode type) {
        new Visitor(source).visitClass(type);
    }

    private final class Visitor extends ClassCodeVisitorSupport {
        private final SourceUnit source;
        private ClassNode current;

        private Visitor(SourceUnit source) {
            this.source = source;
        }

        @Override
        protected SourceUnit getSourceUnit() {
            return source;
        }

        @Override
        public void visitClass(ClassNode node) {
            current = node;
            checkType(node.getUnresolvedSuperClass(false), node);
            for (ClassNode type : node.getInterfaces())
                if (!type.getName().equals("groovy.lang.GroovyObject")) checkType(type, node);
            super.visitClass(node);
        }

        @Override
        public void visitField(FieldNode node) {
            if (!node.isSynthetic()) {
                checkStatic(node);
                checkType(node.getOriginType(), node);
            }
            super.visitField(node);
        }

        // 没有访问修饰符的字段是属性，对应的字段节点标记为 synthetic
        @Override
        public void visitProperty(PropertyNode node) {
            checkStatic(node.getField());
            checkType(node.getOriginType(), node);
            super.visitProperty(node);
        }

        private void checkStatic(FieldNode node) {
            if (node.isStatic() && !node.isFinal())
                addError("不允许使用可变静态字段 " + node.getName(), node);
        }

        @Override
        protected void visitConstructorOrMethod(MethodNode node, boolean constructor) {
            if (isUserCode(node)) {
                if (!constructor && SandboxPolicy.isReflective(node.getName()))
                    addError("不允许声明方法 " + node.getName(), node);
                checkSignature(node.getReturnType(), node);
                for (Parameter parameter : node.getParameters())
                    checkSignature(parameter.getType(), node);
            }
            super.visitConstructorOrMethod(node, constructor);
        }

        @Override
        public void visitClassExpression(ClassExpression node) {
            checkType(node.getType(), node);
        }

        @Override
        public void visitConstructorCallExpression(ConstructorCallExpression node) {
            if (!node.isSpecialCall()) checkType(node.getType(), node);
            super.visitConstructorCallExpression(node);
        }

        @Override
        public void visitCastExpression(CastExpression node) {
            checkType(node.getType(), node);
            super.visitCastExpression(node);
        }

        @Override
        public void visitArrayExpression(ArrayExpression node) {
            checkType(node.getElementType(), node);
            super.visitArrayExpression(node);
        }

        @Override
        public void visitVariableExpression(VariableExpression node) {
            if (node.getAccessedVariable() == node) checkType(node.getOriginType(), node);
            super.visitVariableExpression(node);
        }

        @Override
        public void visitMethodCallExpression(MethodCallExpression node) {
            String name = node.getMethodAsString();
            boolean own =
                    node.getObjectExpression() instanceof VariableExpression target
                            && target.isThisExpression()
                            && name != null
                            && isOwnMethod(name);
            if (!own || SandboxPolicy.isReflective(name)) checkName(name, node);
            super.visitMethodCallExpression(node);
        }

        @Override
        public void visitStaticMethodCallExpression(StaticMethodCallExpression node) {
            checkType(node.getOwnerType(), node);
            checkName(node.getMethod(), node);
            super.visitStaticMethodCallExpression(node);
        }

        @Override
        public void visitPropertyExpression(PropertyExpression node) {
            checkName(node.getPropertyAsString(), node);
            super.visitPropertyExpression(node);
        }

        // 下标中的字符串常量等同于属性名；STRICT 的读取由字节码检查区分 Map 与普通对象
        @Override
        public void visitBinaryExpression(BinaryExpression node) {
            if (!policy.isStrict()) checkSubscript(node);
            if (Types.isAssignment(node.getOperation().getType())) checkSubscript(node.getLeftExpression());
            super.visitBinaryExpression(node);
        }

        private void checkSubscript(Expression node) {
            if (node instanceof BinaryExpression subscript
                    && subscript.getOperation().getType() == Types.LEFT_SQUARE_BRACKET
                    && subscript.getRightExpression() instanceof ConstantExpression constant
                    && constant.getValue() instanceof String name) checkName(name, node);
        }

        @Override
        public void visitAttributeExpression(AttributeExpression node) {
            addError("不允许直接访问字段 .@" + node.getPropertyAsString(), node);
        }

        // 方法指针按名称动态分派，可以绕过静态类型检查
        @Override
        public void visitMethodPointerExpression(MethodPointerExpression node) {
            checkName(node.getMethodName().getText(), node);
            if (policy.isStrict()) addError("不允许使用方法指针 .&", node);
            super.visitMethodPointerExpression(node);
        }

        @Override
        public void visitMethodReferenceExpression(MethodReferenceExpression node) {
            String name = node.getMethodName().getText();
            checkName(name, node);
            if (policy.isStrict() && !isDeclaredMethod(node.getExpression(), name))
                addError("方法引用只支持 类名::方法 和 this::方法，且不能引用扩展方法: " + name, node);
            super.visitMethodPointerExpression(node);
        }

        private boolean isDeclaredMethod(Expression target, String name) {
            if (target instanceof VariableExpression variable && variable.isThisExpression())
                return true;
            if (!(target instanceof ClassExpression)) return false;
            ClassNode type = target.getType();
            if (name.equals("new")) return true;
            return policy.allowsMethod(type, name)
                    && (!type.getMethods(name).isEmpty()
                            || type.getAllInterfaces().stream()
                                    .anyMatch(
                                            parent -> !parent.getDeclaredMethods(name).isEmpty()));
        }

        private boolean isOwnMethod(String name) {
            for (ClassNode type = current; type != null; type = type.getOuterClass())
                if (!type.getDeclaredMethods(name).isEmpty()) return true;
            return false;
        }

        private void checkType(ClassNode type, ASTNode node) {
            if (type == null || !isUserCode(node)) return;
            if (!policy.allowsType(type)) addError("不允许使用类型 " + type.getName(), node);
            checkGenerics(type, node);
        }

        private void checkSignature(ClassNode type, ASTNode node) {
            if (!policy.allowsSignatureType(type))
                addError("不允许使用类型 " + type.getName(), node);
            checkGenerics(type, node);
        }

        // 占位符的上界可能引用自身，不再展开
        private void checkGenerics(ClassNode type, ASTNode node) {
            while (type.isArray()) type = type.getComponentType();
            if (type.isGenericsPlaceHolder() || type.getGenericsTypes() == null) return;
            for (GenericsType argument : type.getGenericsTypes())
                if (!argument.isPlaceholder() && !argument.isWildcard())
                    checkType(argument.getType(), node);
        }

        // 方法名为动态表达式时为 null，STRICT 由静态类型检查拒绝
        private void checkName(String name, ASTNode node) {
            if (name != null && isUserCode(node) && !policy.allowsName(name))
                addError("不允许使用方法或属性 " + name, node);
        }

        // 编译器生成的节点没有源码位置
        private boolean isUserCode(ASTNode node) {
            return node.getLineNumber() > 0;
        }
    }
}
