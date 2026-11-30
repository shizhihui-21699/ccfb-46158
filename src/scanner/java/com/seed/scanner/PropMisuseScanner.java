package com.seed.scanner;

import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;
import com.sun.source.util.Trees;

import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * 扫描引擎: 用 JDK 内置 javac 对整棵源码树做一次内存编译 (parse + 属性阶段),
 * 遍历所有方法调用, 对 getBoolean/getInteger/getLong 调用做键名污点分级。
 *
 * <p>无第三方依赖; 不生成 class 文件, 不执行被测代码。诊断信息由
 * {@link DiagnosticCollector} 静默收集, 不污染标准输出; 即使 analyze 阶段
 * 因类路径缺失失败, parse 出的 AST 仍可遍历, 此时退化为名字匹配。</p>
 */
public class PropMisuseScanner {

    /** 一次整树扫描的结果。 */
    public record ScanResult(List<Finding> findings, List<Diagnostic<? extends JavaFileObject>> diagnostics) {
    }

    private final Path root;

    public PropMisuseScanner(Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    /** 对给定文件集合做一次整树扫描, 不提供额外类路径。 */
    public ScanResult scan(Collection<Path> sourceFiles) throws IOException {
        return scan(sourceFiles, null);
    }

    /**
     * 对给定文件集合做一次整树扫描。
     *
     * @param sourceFiles 待扫描的 .java 文件
     * @param classpath   可选编译类路径 (jar/目录, 平台分隔符分隔),
     *                    用于解析第三方依赖; null 表示不带
     */
    public ScanResult scan(Collection<Path> sourceFiles, String classpath) throws IOException {
        List<Path> absFiles = sourceFiles.stream()
                .map(p -> p.toAbsolutePath().normalize())
                .sorted()
                .toList();

        JavaCompiler compiler = ToolProviderHolder.get();
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        StandardJavaFileManager fileManager =
                compiler.getStandardFileManager(diagnostics, null, StandardCharsets.UTF_8);
        Iterable<? extends JavaFileObject> units =
                fileManager.getJavaFileObjectsFromPaths(absFiles);

        List<String> options = new ArrayList<>(List.of(
                "-proc:none", "-implicit:none", "-Xlint:none",
                "-source", "21", "-target", "21"));
        if (classpath != null && !classpath.isBlank()) {
            options.add("-cp");
            options.add(classpath);
        }

        JavacTask task = (JavacTask) compiler.getTask(
                null, fileManager, diagnostics, options, null, units);

        Iterable<? extends CompilationUnitTree> parsed = task.parse();
        boolean symbolsAvailable;
        try {
            task.analyze();
            symbolsAvailable = true;
        } catch (Exception analyzeFailure) {
            // 类路径缺失等: AST 已解析, 退化为名字匹配
            symbolsAvailable = false;
        }

        Trees trees = Trees.instance(task);
        List<Finding> findings = new ArrayList<>();

        for (CompilationUnitTree cu : parsed) {
            CharSequence source;
            try {
                source = cu.getSourceFile().getCharContent(true);
            } catch (IOException e) {
                source = "";
            }
            TaintClassifier classifier = new TaintClassifier(trees, cu, source);
            final boolean symbols = symbolsAvailable;

            new TreePathScanner<Void, Void>() {
                @Override
                public Void visitMethodInvocation(MethodInvocationTree node, Void unused) {
                    matchTarget(node, getCurrentPath(), symbols, trees)
                            .ifPresent(target -> {
                                if (node.getArguments().isEmpty()) {
                                    return;
                                }
                                ExpressionTree keyArg = node.getArguments().get(0);
                                TreePath methodPath =
                                        TaintClassifier.enclosingMethodPath(getCurrentPath());
                                TaintClassifier.Verdict verdict =
                                        classifier.classify(methodPath, keyArg);
                                if (verdict.level() == TaintLevel.SAFE) {
                                    return;
                                }
                                findings.add(new Finding(
                                        relativize(cu),
                                        classifier.lineOf(node),
                                        target.display(),
                                        verdict.level(),
                                        classifier.snippet(keyArg),
                                        verdict.reason()));
                            });
                    return super.visitMethodInvocation(node, null);
                }
            }.scan(cu, null);
        }

        fileManager.close();
        return new ScanResult(findings, new ArrayList<>(diagnostics.getDiagnostics()));
    }

    /** 兼容旧测试接口: 只取发现列表。 */
    public List<Finding> scanAll(Collection<Path> sourceFiles) throws IOException {
        return scan(sourceFiles).findings();
    }

    private String relativize(CompilationUnitTree cu) {
        String name = cu.getSourceFile().getName();
        try {
            Path p = Path.of(name).toAbsolutePath().normalize();
            if (p.startsWith(root)) {
                return root.relativize(p).toString();
            }
        } catch (Exception ignored) {
            // name 不是合法路径时退回文件名
        }
        return name;
    }

    private Optional<PropApi.Target> matchTarget(MethodInvocationTree node,
                                                 TreePath path,
                                                 boolean symbolsAvailable,
                                                 Trees trees) {
        // 1) 符号精确匹配 (静态导入/全限定名/简单名通吃)
        if (symbolsAvailable) {
            try {
                Element el = trees.getElement(path);
                if (el instanceof ExecutableElement method) {
                    String owner = method.getEnclosingElement().toString();
                    Optional<PropApi.Target> hit = PropApi.matchBySymbol(
                            owner, method.getSimpleName().toString());
                    if (hit.isPresent()) {
                        return hit;
                    }
                }
            } catch (Exception ignored) {
                // 落到名字匹配
            }
        }
        // 2) 退化匹配: 方法名 + 接收者形态, 排除用户自定义同名方法
        if (node.getMethodSelect() instanceof MemberSelectTree ms) {
            return PropApi.matchByName(
                    ms.getExpression().toString(), ms.getIdentifier().toString());
        }
        return Optional.empty();
    }

    /** 递归收集 root 下所有 java 文件。 */
    public static List<Path> collectJavaFiles(Path root) throws IOException {
        try (Stream<Path> walk = Files.walk(root)) {
            return walk
                    .filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".java"))
                    .sorted()
                    .toList();
        }
    }

    /** 延迟取系统编译器, 缺 JDK (只有 JRE) 时给出明确错误。 */
    private static final class ToolProviderHolder {
        static JavaCompiler get() {
            JavaCompiler compiler = javax.tools.ToolProvider.getSystemJavaCompiler();
            if (compiler == null) {
                throw new IllegalStateException(
                        "未找到系统 Java 编译器, 请使用 JDK (而非 JRE) 运行扫描器");
            }
            return compiler;
        }
    }
}
