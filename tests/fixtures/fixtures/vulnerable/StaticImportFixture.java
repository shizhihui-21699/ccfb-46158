package fixtures.vulnerable;

import static java.lang.Boolean.getBoolean;

/**
 * 静态导入形态: 符号匹配必须仍能识别出 java.lang.Boolean.getBoolean。
 */
public class StaticImportFixture {

    public boolean check(String flagFromRequest) {
        return getBoolean(flagFromRequest);
    }
}
