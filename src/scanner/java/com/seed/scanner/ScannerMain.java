package com.seed.scanner;

import javax.tools.Diagnostic;
import javax.tools.JavaFileObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * 命令行入口。
 *
 * <pre>
 * 用法:
 *   java -cp build/scanner com.seed.scanner.ScannerMain [选项] <扫描根目录>
 *
 * 选项:
 *   --json              以 JSON 输出 (默认: 人读文本)
 *   --min-severity LEVEL  最低输出级别 HIGH|MEDIUM (默认 HIGH;
 *                         MEDIUM 表示同时输出需人工复核项; SAFE 永不输出)
 *   --fail-on MEDIUM    CI 模式: 出现 MEDIUM 也以非零码退出
 *                       (默认仅 HIGH 使退出码为 1)
 *   -h, --help          帮助
 *
 * 退出码:
 *   0  没有达到阈值的发现
 *   1  存在 HIGH 发现 (或 --fail-on MEDIUM 时存在 MEDIUM)
 *   2  用法错误 / 路径不可读
 * </pre>
 */
public final class ScannerMain {

    private enum OutputFormat { TEXT, JSON }

    private ScannerMain() {
    }

    public static void main(String[] args) {
        try {
            int code = run(args);
            System.exit(code);
        } catch (IllegalArgumentException e) {
            System.err.println("参数错误: " + e.getMessage());
            System.exit(2);
        } catch (IOException e) {
            System.err.println("扫描失败: " + e.getMessage());
            System.exit(2);
        }
    }

    static int run(String[] args) throws IOException {
        OutputFormat format = OutputFormat.TEXT;
        TaintLevel minLevel = TaintLevel.HIGH;
        boolean failOnMedium = false;
        boolean verbose = false;
        String classpath = null;
        Path root = null;

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--json" -> format = OutputFormat.JSON;
                case "--verbose" -> verbose = true;
                case "--classpath", "-cp" -> {
                    requireValue(args, ++i, "--classpath");
                    classpath = args[i];
                }
                case "--min-severity" -> {
                    requireValue(args, ++i, "--min-severity");
                    minLevel = parseLevel(args[i]);
                }
                case "--fail-on" -> {
                    requireValue(args, ++i, "--fail-on");
                    if (!"MEDIUM".equalsIgnoreCase(args[i])) {
                        throw new IllegalArgumentException(
                                "--fail-on 目前只支持 MEDIUM");
                    }
                    failOnMedium = true;
                }
                case "-h", "--help" -> {
                    printHelp();
                    return 0;
                }
                default -> {
                    if (args[i].startsWith("-")) {
                        throw new IllegalArgumentException("未知选项: " + args[i]);
                    }
                    if (root != null) {
                        throw new IllegalArgumentException("只接受一个扫描根目录");
                    }
                    root = Path.of(args[i]);
                }
            }
        }

        if (root == null) {
            printHelp();
            throw new IllegalArgumentException("缺少扫描根目录");
        }
        if (!Files.exists(root) || !Files.isDirectory(root)) {
            throw new IllegalArgumentException("扫描根目录不存在或不是目录: " + root);
        }

        List<Path> files = PropMisuseScanner.collectJavaFiles(root);
        PropMisuseScanner scanner = new PropMisuseScanner(root);
        PropMisuseScanner.ScanResult result = scanner.scan(files, classpath);
        final TaintLevel threshold = minLevel;
        List<Finding> findings = result.findings().stream()
                .filter(f -> f.level().ordinal() >= threshold.ordinal())
                .sorted(ScannerMain::ordering)
                .toList();

        long errorCount = result.diagnostics().stream()
                .filter(d -> d.getKind() == Diagnostic.Kind.ERROR).count();
        if (verbose && !result.diagnostics().isEmpty()) {
            System.err.println("[诊断] 共 " + result.diagnostics().size()
                    + " 条 (其中错误 " + errorCount + " 条); "
                    + (errorCount > 0 ? "符号解析降级为名字匹配" : "符号解析正常"));
            for (Diagnostic<? extends JavaFileObject> d : result.diagnostics()) {
                System.err.println("  " + d.getKind() + " "
                        + (d.getSource() != null ? d.getSource().getName() + ":" : "")
                        + d.getLineNumber() + " " + d.getMessage(null));
            }
        } else if (errorCount > 0) {
            System.err.println("[提示] 检测到 " + errorCount
                    + " 条编译诊断 (多为外部依赖缺失), 已自动降级为名字匹配; "
                    + "加 --verbose 查看详情");
        }

        if (format == OutputFormat.JSON) {
            printJson(files.size(), findings);
        } else {
            printText(root, files.size(), findings);
        }

        boolean blocking = findings.stream().anyMatch(f -> f.level() == TaintLevel.HIGH)
                || (failOnMedium && findings.stream()
                        .anyMatch(f -> f.level() == TaintLevel.MEDIUM));
        return blocking ? 1 : 0;
    }

    private static int ordering(Finding a, Finding b) {
        int bySeverity = b.level().ordinal() - a.level().ordinal();
        if (bySeverity != 0) {
            return bySeverity;
        }
        int byFile = a.relativePath().compareTo(b.relativePath());
        if (byFile != 0) {
            return byFile;
        }
        return Long.compare(a.line(), b.line());
    }

    private static TaintLevel parseLevel(String raw) {
        return switch (raw.toUpperCase()) {
            case "HIGH" -> TaintLevel.HIGH;
            case "MEDIUM" -> TaintLevel.MEDIUM;
            default -> throw new IllegalArgumentException(
                    "--min-severity 只支持 HIGH 或 MEDIUM");
        };
    }

    private static void requireValue(String[] args, int idx, String option) {
        if (idx >= args.length) {
            throw new IllegalArgumentException(option + " 缺少取值");
        }
    }

    private static void printText(Path root, int fileCount, List<Finding> findings) {
        System.out.println("扫描根目录: " + root.toAbsolutePath().normalize());
        System.out.println("Java 文件数: " + fileCount);
        if (findings.isEmpty()) {
            System.out.println("结果: 未发现 getBoolean/getInteger/getLong 键名误用");
            return;
        }
        long high = findings.stream().filter(f -> f.level() == TaintLevel.HIGH).count();
        long medium = findings.stream().filter(f -> f.level() == TaintLevel.MEDIUM).count();
        System.out.println("结果: HIGH " + high + " 处, MEDIUM " + medium + " 处");
        System.out.println("-".repeat(78));
        for (Finding f : findings) {
            System.out.println("[" + f.level() + "] " + f.relativePath() + ":" + f.line());
            System.out.println("    API : " + f.api());
            System.out.println("    键名: " + f.keySnippet());
            System.out.println("    原因: " + f.reason());
        }
    }

    private static void printJson(int fileCount, List<Finding> findings) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n");
        sb.append("  \"scannedJavaFiles\": ").append(fileCount).append(",\n");
        sb.append("  \"findingCount\": ").append(findings.size()).append(",\n");
        sb.append("  \"findings\": [\n");
        for (int i = 0; i < findings.size(); i++) {
            sb.append("    ").append(findings.get(i).toJson());
            if (i < findings.size() - 1) {
                sb.append(",");
            }
            sb.append("\n");
        }
        sb.append("  ]\n}\n");
        System.out.print(sb);
    }

    private static void printHelp() {
        System.out.println("""
                系统属性键名误用扫描器
                检测 Boolean.getBoolean / Integer.getInteger / Long.getLong 中
                键名受请求输入控制的误用; 字面量/编译期常量键名 (合法的系统属性
                读取) 判定为 SAFE, 不输出、不误报。

                用法:
                  java -cp <classpath> com.seed.scanner.ScannerMain [选项] <扫描根目录>

                选项:
                  --json                 JSON 输出
                  --classpath PATH       被测代码的编译类路径 (jar/目录, : 分隔),
                                         减少外部依赖缺失导致的符号降级
                  --min-severity LEVEL   HIGH (默认) 或 MEDIUM
                  --fail-on MEDIUM       MEDIUM 也导致非零退出码
                  --verbose              输出 javac 诊断 (排查符号解析降级)
                  -h, --help             帮助

                退出码: 0=干净  1=存在阻断级发现  2=用法/IO 错误""");
    }
}
