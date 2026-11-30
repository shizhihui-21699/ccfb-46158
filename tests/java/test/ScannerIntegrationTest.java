package test;

import com.seed.scanner.Finding;
import com.seed.scanner.PropMisuseScanner;
import com.seed.scanner.TaintLevel;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * 扫描器集成测试:
 * 1) 脆弱夹具必须被逐形态检出 (HIGH/MEDIUM 分类正确);
 * 2) 安全夹具零发现 (防误报回归);
 * 3) 真实生产源码 src/main 扫描结果为零 (合法系统属性读取不被误报);
 * 4) legacy 漏洞代码必须能被扫出。
 */
public class ScannerIntegrationTest {

    private final Asserts asserts;

    public ScannerIntegrationTest(Asserts asserts) {
        this.asserts = asserts;
    }

    public void run() throws IOException {
        Path workspace = locateWorkspace();
        Path fixtures = workspace.resolve("tests/fixtures");
        Path mainSrc = workspace.resolve("src/main");
        Path legacySrc = workspace.resolve("src/legacy");

        List<Finding> vulnFindings = scan(fixtures.resolve("fixtures/vulnerable"));
        List<Finding> safeFindings = scan(fixtures.resolve("fixtures/safe"));
        List<Finding> mainFindings = scan(mainSrc);
        List<Finding> legacyFindings = scan(legacySrc);

        asserts.check("脆弱夹具: 检出 8 处 HIGH (参数/局部/调用/拼接/重载2/静态导入/降级兜底)",
                () -> {
                    long high = vulnFindings.stream()
                            .filter(f -> f.level() == TaintLevel.HIGH).count();
                    asserts.assertEquals(high, 8L, "HIGH 数量");
                });

        asserts.check("脆弱夹具: 检出 2 处 MEDIUM (实例字段/三元表达式)", () -> {
            long medium = vulnFindings.stream()
                    .filter(f -> f.level() == TaintLevel.MEDIUM).count();
            asserts.assertEquals(medium, 2L, "MEDIUM 数量");
        });

        asserts.check("脆弱夹具: 三种目标 API 全部覆盖", () -> {
            List<String> apis = vulnFindings.stream().map(Finding::api).distinct().toList();
            asserts.assertTrue(apis.contains("java.lang.Boolean.getBoolean"),
                    "覆盖 Boolean.getBoolean");
            asserts.assertTrue(apis.contains("java.lang.Integer.getInteger"),
                    "覆盖 Integer.getInteger");
            asserts.assertTrue(apis.contains("java.lang.Long.getLong"),
                    "覆盖 Long.getLong");
        });

        asserts.check("脆弱夹具: 静态导入的 getBoolean 也被符号匹配识别", () -> {
            Optional<Finding> hit = vulnFindings.stream()
                    .filter(f -> f.relativePath().contains("StaticImportFixture"))
                    .findFirst();
            asserts.assertTrue(hit.isPresent(), "静态导入夹具应被检出");
            asserts.assertTrue(hit.isPresent()
                    && hit.get().api().equals("java.lang.Boolean.getBoolean"),
                    "解析为 java.lang.Boolean.getBoolean");
        });

        asserts.check("脆弱夹具: HIGH 原因说明包含污点来源", () -> {
            Optional<Finding> paramCase = vulnFindings.stream()
                    .filter(f -> f.keySnippet().equals("approvalFlag"))
                    .findFirst();
            asserts.assertTrue(paramCase.isPresent(), "参数形态存在");
            asserts.assertTrue(paramCase.isPresent()
                            && paramCase.get().reason().contains("方法参数"),
                    "原因指向方法参数来源");
        });

        asserts.check("安全夹具: 零发现 (字面量/常量/常量拼接/局部字面量全部 SAFE)",
                () -> asserts.assertEquals(safeFindings.size(), 0,
                        "安全夹具不得有误报, 实际: " + safeFindings));

        asserts.check("生产源码 src/main: 零发现 (FeatureFlags 合法读取不被误报)",
                () -> asserts.assertEquals(mainFindings.size(), 0,
                        "生产代码不得有误报, 实际: " + mainFindings));

        asserts.check("legacy 漏洞代码: 旧实现被 HIGH 检出", () -> {
            long high = legacyFindings.stream()
                    .filter(f -> f.level() == TaintLevel.HIGH).count();
            asserts.assertEquals(high, 1L, "legacy 应有 1 处 HIGH");
            asserts.assertTrue(legacyFindings.stream()
                            .anyMatch(f -> f.api().equals("java.lang.Boolean.getBoolean")),
                    "命中 Boolean.getBoolean");
        });

        asserts.check("发现记录带准确行号与键名片段", () -> {
            Finding f = vulnFindings.stream()
                    .filter(x -> x.relativePath().contains("VulnerableFixture"))
                    .findFirst().orElseThrow(() -> new AssertionError("无发现"));
            asserts.assertTrue(f.line() > 0, "行号为正");
            asserts.assertTrue(!f.keySnippet().isBlank(), "键名片段非空");
        });

        asserts.check("降级路径: analyze 失败时名字匹配仍检出, 且自定义同名方法不误报", () -> {
            Optional<Finding> fallback = vulnFindings.stream()
                    .filter(f -> f.relativePath().contains("FallbackNameMatchFixture"))
                    .findFirst();
            asserts.assertTrue(fallback.isPresent(),
                    "缺依赖降级后仍应检出 Boolean.getBoolean 误用");
            asserts.assertTrue(fallback.isPresent()
                            && fallback.get().api().equals("java.lang.Boolean.getBoolean"),
                    "API 归属正确");
            asserts.assertTrue(vulnFindings.stream()
                            .noneMatch(f -> f.relativePath().contains("FallbackNameMatchFixture")
                                    && f.keySnippet().contains("anything-goes-here")),
                    "用户自定义 CustomBoolean.getBoolean 不得被误报");
        });
    }

    private List<Finding> scan(Path dir) throws IOException {
        PropMisuseScanner scanner = new PropMisuseScanner(dir);
        return scanner.scan(PropMisuseScanner.collectJavaFiles(dir)).findings();
    }

    /** 从工作目录向上找含 tests/fixtures 的工程根。 */
    private Path locateWorkspace() {
        Path p = Path.of("").toAbsolutePath();
        for (int i = 0; i < 6 && p != null; i++) {
            if (Files.isDirectory(p.resolve("tests/fixtures"))) {
                return p;
            }
            p = p.getParent();
        }
        throw new IllegalStateException("无法定位工程根 (tests/fixtures)");
    }
}
