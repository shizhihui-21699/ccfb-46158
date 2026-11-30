package fixtures.vulnerable;

/**
 * 扫描器测试夹具 —— 故意包含各种 getBoolean/getInteger/getLong 误用形态。
 * 本文件不参与生产编译, 仅由扫描器在内存中解析。
 */
public class VulnerableFixture {

    /** 实例字段: 扫描器无法在过程内确定其赋值来源 -> MEDIUM。 */
    private String fieldKey;

    static final String COMPILE_TIME_CONSTANT = "seed.fixture.constant";

    // 1) 键名直接来自方法参数 -> HIGH
    public boolean checkFromParameter(String approvalFlag) {
        return Boolean.getBoolean(approvalFlag);
    }

    // 2) 键名来自参数赋值的局部变量 -> HIGH (过程内追溯)
    public int checkFromLocal(String headerValue) {
        String key = headerValue;
        return Integer.getInteger(key);
    }

    // 3) 键名来自方法调用返回值 -> HIGH
    public long checkFromInvocation(StringLookup lookup) {
        return Long.getLong(lookup.lookup("approval"));
    }
    // 4) 字面量拼接参数 -> HIGH
    public boolean checkConcat(String suffix) {
        return Boolean.getBoolean("seed." + suffix);
    }

    // 5) 实例字段 -> MEDIUM
    public boolean checkField() {
        return Boolean.getBoolean(fieldKey);
    }

    // 6) 三元表达式 -> MEDIUM
    public boolean checkTernary(boolean cond, String a, String b) {
        return Boolean.getBoolean(cond ? a : b);
    }

    // 7) 字面量键名 -> SAFE, 不应报
    public boolean checkLiteral() {
        return Boolean.getBoolean("seed.fixture.literal");
    }

    // 8) 编译期常量键名 -> SAFE, 不应报
    public boolean checkConstant() {
        return Boolean.getBoolean(COMPILE_TIME_CONSTANT);
    }

    // 9) 局部变量由字面量赋值 -> SAFE, 不应报
    public int checkLocalLiteral() {
        String key = "seed.fixture.local-literal";
        return Integer.getInteger(key);
    }

    // 10) 常量拼接 -> SAFE, 不应报
    public boolean checkConstantConcat() {
        return Boolean.getBoolean("seed." + COMPILE_TIME_CONSTANT);
    }

    // 11) 两参/三参重载同样覆盖 -> HIGH
    public Integer checkOverloads(String key, int dflt) {
        Integer a = Integer.getInteger(key, dflt);
        Long b = Long.getLong(key, 2L);
        return a + b.intValue();
    }
}
