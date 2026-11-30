package com.seed.scanner;

import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.BinaryTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.LiteralTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.SourcePositions;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;
import com.sun.source.util.Trees;

import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.VariableElement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 过程内污点分析: 判定传给 getBoolean/getInteger/getLong 的键名表达式
 * 是否受请求输入控制。
 *
 * <p>分级规则:</p>
 * <ul>
 *   <li>SAFE —— 字面量, 或编译期常量 (static final String 字面量/常量拼接):
 *       调用意图就是读系统属性, 不报。</li>
 *   <li>HIGH —— 方法参数、this 字段、方法调用返回值 (如 getHeader) 及其流转:
 *       键名可被请求方控制, 高度疑似把"属性查询"当"文本解析"误用。</li>
 *   <li>MEDIUM —— 来源无法静态确定 (实例字段、三元、外部表达式等):
 *       人工复核, 默认不阻断 CI。</li>
 * </ul>
 */
class TaintClassifier {

    private final Trees trees;
    private final SourcePositions positions;
    private final CharSequence source;
    private final CompilationUnitTree cu;

    /** 当前方法内的局部变量声明: Element -> VariableTree。 */
    private Map<Element, VariableTree> locals = Map.of();
    /** 当前方法内对局部变量的赋值: Element -> 所有右值表达式。 */
    private Map<Element, List<ExpressionTree>> assignments = Map.of();

    TaintClassifier(Trees trees, CompilationUnitTree cu, CharSequence source) {
        this.trees = trees;
        this.positions = trees.getSourcePositions();
        this.cu = cu;
        this.source = source;
    }

    /** 分类结果。 */
    record Verdict(TaintLevel level, String reason) {
    }

    /** 在某个方法路径内分类键名表达式。 */
    Verdict classify(TreePath methodPath, ExpressionTree keyExpr) {
        collectMethodLocals(methodPath);
        return classifyWithGuard(keyExpr, new HashSet<>());
    }

    private void collectMethodLocals(TreePath methodPath) {
        locals = new HashMap<>();
        assignments = new HashMap<>();
        new TreePathScanner<Void, Void>() {
            @Override
            public Void visitVariable(VariableTree node, Void unused) {
                Element el = trees.getElement(getCurrentPath());
                if (el != null && el.getKind() == ElementKind.LOCAL_VARIABLE) {
                    locals.put(el, node);
                }
                return super.visitVariable(node, null);
            }

            @Override
            public Void visitAssignment(AssignmentTree node, Void unused) {
                if (node.getVariable() instanceof IdentifierTree id) {
                    Element el = trees.getElement(
                            new TreePath(getCurrentPath(), node.getVariable()));
                    if (el != null && el.getKind() == ElementKind.LOCAL_VARIABLE) {
                        assignments.computeIfAbsent(el, k -> new ArrayList<>())
                                .add(node.getExpression());
                    }
                }
                return super.visitAssignment(node, null);
            }
        }.scan(methodPath, null);
    }

    private Verdict classifyWithGuard(ExpressionTree expr, Set<Element> seen) {
        if (expr == null) {
            return new Verdict(TaintLevel.MEDIUM, "键名表达式无法解析, 需人工复核");
        }
        switch (expr.getKind()) {
            case STRING_LITERAL -> {
                // 文本块在 AST 中同样是 STRING_LITERAL
                return new Verdict(TaintLevel.SAFE,
                        "键名是字符串字面量, 属于有意读取系统属性");
            }
            case PARENTHESIZED -> {
                return classifyWithGuard(
                        ((ParenthesizedTree) expr).getExpression(), seen);
            }
            case IDENTIFIER -> {
                return classifyIdentifier((IdentifierTree) expr, seen);
            }
            case MEMBER_SELECT -> {
                return classifyMemberSelect((MemberSelectTree) expr);
            }
            case PLUS -> {
                return classifyConcat((BinaryTree) expr, seen);
            }
            case ASSIGNMENT -> {
                return classifyWithGuard(((AssignmentTree) expr).getExpression(), seen);
            }
            case METHOD_INVOCATION -> {
                return new Verdict(TaintLevel.HIGH,
                        "键名来自方法调用返回值 (典型如 request.getHeader(...)), 可被请求方控制");
            }
            case CONDITIONAL_EXPRESSION -> {
                return new Verdict(TaintLevel.MEDIUM,
                        "键名来自三元表达式, 来源不确定, 需人工复核");
            }
            default -> {
                return new Verdict(TaintLevel.MEDIUM,
                        "键名表达式类型 " + expr.getKind() + " 无法静态确定, 需人工复核");
            }
        }
    }

    private Verdict classifyIdentifier(IdentifierTree id, Set<Element> seen) {
        Element el = trees.getElement(trees.getPath(cu, id));
        if (el == null) {
            return new Verdict(TaintLevel.MEDIUM,
                    "标识符 " + id.getName() + " 无法解析, 需人工复核");
        }
        // 编译期常量 (static final String = "literal"): 安全
        if (el.getKind() == ElementKind.FIELD
                && el.getModifiers().contains(Modifier.STATIC)) {
            Object constant = ((VariableElement) el).getConstantValue();
            if (constant instanceof String) {
                return new Verdict(TaintLevel.SAFE,
                        "键名是编译期常量 " + el.getSimpleName() + " (=\"" + constant + "\")");
            }
        }
        switch (el.getKind()) {
            case PARAMETER -> {
                return new Verdict(TaintLevel.HIGH,
                        "键名直接来自方法参数 " + el.getSimpleName() + ", 可被请求方控制");
            }
            case LOCAL_VARIABLE -> {
                if (!seen.add(el)) {
                    return new Verdict(TaintLevel.MEDIUM,
                            "局部变量 " + el.getSimpleName() + " 存在循环/递归定义, 需人工复核");
                }
                return classifyLocal(el, seen);
            }
            case FIELD, ENUM_CONSTANT -> {
                return new Verdict(TaintLevel.MEDIUM,
                        "键名来自字段 " + el.getSimpleName() + ", 其赋值点不在当前方法内, 需人工复核");
            }
            default -> {
                return new Verdict(TaintLevel.MEDIUM,
                        "键名来自 " + el.getKind() + " 元素 " + el.getSimpleName() + ", 需人工复核");
            }
        }
    }

    private Verdict classifyLocal(Element local, Set<Element> seen) {
        List<ExpressionTree> sources = new ArrayList<>();
        VariableTree decl = locals.get(local);
        if (decl != null && decl.getInitializer() != null) {
            sources.add(decl.getInitializer());
        }
        sources.addAll(assignments.getOrDefault(local, List.of()));
        if (sources.isEmpty()) {
            return new Verdict(TaintLevel.MEDIUM,
                    "局部变量 " + local.getSimpleName() + " 无可见赋值, 需人工复核");
        }
        Verdict worst = null;
        for (ExpressionTree src : sources) {
            Verdict v = classifyWithGuard(src, seen);
            if (worst == null || v.level().ordinal() > worst.level().ordinal()) {
                worst = v;
            }
        }
        return new Verdict(worst.level(),
                "局部变量 " + local.getSimpleName() + " 追溯: " + worst.reason());
    }

    private Verdict classifyMemberSelect(MemberSelectTree ms) {
        Element el = trees.getElement(trees.getPath(cu, ms));
        if (el instanceof VariableElement ve) {
            Object constant = ve.getConstantValue();
            if (constant instanceof String s) {
                return new Verdict(TaintLevel.SAFE,
                        "键名是编译期常量 " + ms + " (=\"" + s + "\")");
            }
            if (el.getKind() == ElementKind.FIELD) {
                return new Verdict(TaintLevel.MEDIUM,
                        "键名来自字段 " + ms + ", 其赋值点不在当前方法内, 需人工复核");
            }
        }
        return new Verdict(TaintLevel.MEDIUM,
                "成员表达式 " + ms + " 无法静态确定, 需人工复核");
    }

    private Verdict classifyConcat(BinaryTree binary, Set<Element> seen) {
        Verdict left = classifyWithGuard(binary.getLeftOperand(), seen);
        Verdict right = classifyWithGuard(binary.getRightOperand(), seen);
        TaintLevel level = left.level().ordinal() >= right.level().ordinal()
                ? left.level() : right.level();
        if (level == TaintLevel.SAFE) {
            return new Verdict(TaintLevel.SAFE, "常量字符串拼接, 键名编译期可确定");
        }
        return new Verdict(level, "字符串拼接中含不可信部分: "
                + (left.level() != TaintLevel.SAFE ? left.reason() : right.reason()));
    }

    /** 取树节点对应的源码文本 (单行截断)。 */
    String snippet(Tree tree) {
        long start = positions.getStartPosition(cu, tree);
        long end = positions.getEndPosition(cu, tree);
        if (start < 0 || end <= start) {
            return "";
        }
        String text = source.subSequence((int) start, (int) end).toString();
        text = text.replaceAll("\\s+", " ").trim();
        return text.length() <= 120 ? text : text.substring(0, 117) + "...";
    }

    long lineOf(Tree tree) {
        long pos = positions.getStartPosition(cu, tree);
        return pos < 0 ? -1 : cu.getLineMap().getLineNumber(pos);
    }

    /** 找包含指定路径的最近方法/类初值路径, 用于收集过程内局部变量。 */
    static TreePath enclosingMethodPath(TreePath p) {
        TreePath cur = p;
        while (cur != null) {
            Tree leaf = cur.getLeaf();
            if (leaf instanceof MethodTree || leaf instanceof ClassTree
                    || leaf instanceof CompilationUnitTree) {
                return cur;
            }
            cur = cur.getParentPath();
        }
        return p;
    }
}
