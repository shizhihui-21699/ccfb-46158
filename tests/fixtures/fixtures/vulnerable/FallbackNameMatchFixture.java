package fixtures.vulnerable;

/**
 * 名字匹配兜底夹具: 故意引用一个不存在的外部类型 MissingExternalType,
 * 使 javac 的 analyze 阶段失败、符号不可用, 扫描器必须退化为
 * "方法名 + 接收者形态"匹配并仍能检出误用 (静态导入形态在降级时
 * 无法识别, 属于已知限制, 由符号匹配在正常路径覆盖)。
 */
public class FallbackNameMatchFixture {

    public boolean check(MissingExternalType request) {
        String flag = request.getHeader("x-approval");
        return Boolean.getBoolean(flag);
    }

    /** 用户自定义的同名方法不得被误判为 java.lang.Boolean.getBoolean。 */
    static class CustomBoolean {
        static boolean getBoolean(String name) {
            return false;
        }
    }

    public boolean customSameNameIsNotFlagged() {
        return CustomBoolean.getBoolean("anything-goes-here");
    }
}
