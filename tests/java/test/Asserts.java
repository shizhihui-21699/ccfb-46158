package test;

/** 零依赖的极简断言框架。 */
public final class Asserts {

    private int passed;
    private int failed;

    public void check(String name, Runnable caseBody) {
        try {
            caseBody.run();
            passed++;
            System.out.println("  PASS " + name);
        } catch (AssertionError | RuntimeException e) {
            failed++;
            System.out.println("  FAIL " + name + " -> " + e.getMessage());
        }
    }

    public void assertTrue(boolean cond, String message) {
        if (!cond) {
            throw new AssertionError(message);
        }
    }

    public void assertFalse(boolean cond, String message) {
        assertTrue(!cond, message);
    }

    public void assertEquals(Object actual, Object expected, String message) {
        if (!java.util.Objects.equals(actual, expected)) {
            throw new AssertionError(message + " (期望=" + expected + ", 实际=" + actual + ")");
        }
    }

    public void expectThrows(Class<? extends Throwable> expected, Runnable body, String message) {
        try {
            body.run();
        } catch (RuntimeException e) {
            if (expected.isInstance(e)) {
                return;
            }
            throw new AssertionError(message + " (期望异常=" + expected.getSimpleName()
                    + ", 实际=" + e.getClass().getSimpleName() + ")");
        }
        throw new AssertionError(message + " (未抛出期望异常 " + expected.getSimpleName() + ")");
    }

    public int passed() {
        return passed;
    }

    public int failed() {
        return failed;
    }
}
