package fixtures.safe;

/**
 * 扫描器测试夹具 —— 全部是键名编译期可确定的合法系统属性读取,
 * 扫描结果必须为 0 (防误报回归)。
 */
public class SafeFixture {

    static final String AUDIT_KEY = "seed.safe.audit";
    static final String TIMEOUT_KEY = "seed.safe.timeout";

    public boolean auditEnabled() {
        return Boolean.getBoolean("seed.safe.audit");
    }

    public int timeoutSeconds() {
        Integer v = Integer.getInteger("seed.safe.timeout");
        return v == null ? 30 : v;
    }

    public long maxBytes() {
        return Long.getLong("seed.safe.max-bytes", 1024L);
    }

    public boolean viaConstant() {
        return Boolean.getBoolean(AUDIT_KEY);
    }

    public int viaConstantConcat() {
        return Integer.getInteger("seed." + TIMEOUT_KEY);
    }

    public boolean viaLocalLiteral() {
        String key = "seed.safe.local";
        return Boolean.getBoolean(key);
    }
}
