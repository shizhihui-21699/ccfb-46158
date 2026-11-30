package test;

import java.io.IOException;

/** 测试总入口。 */
public final class AllTests {

    private AllTests() {
    }

    public static void main(String[] args) throws IOException {
        Asserts asserts = new Asserts();

        System.out.println("== ApprovalVerifierTest ==");
        new ApprovalVerifierTest(asserts).run();

        System.out.println("== ExploitRegressionTest ==");
        new ExploitRegressionTest(asserts).run();

        System.out.println("== ScannerIntegrationTest ==");
        new ScannerIntegrationTest(asserts).run();

        System.out.println();
        System.out.println("总计: " + asserts.passed() + " 通过, "
                + asserts.failed() + " 失败");
        if (asserts.failed() > 0) {
            System.exit(1);
        }
    }
}
