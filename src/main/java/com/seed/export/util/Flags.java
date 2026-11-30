package com.seed.export.util;

/**
 * 严格的文本 -> 布尔/整数解析工具。
 *
 * <p><b>背景:</b> JDK 中 {@code Boolean.getBoolean(String)} 名字看起来像
 * "把文本解析成布尔值", 但它的真实语义是
 * {@code Boolean.parseBoolean(System.getProperty(name))} —— 按名字查运行时
 * 系统属性, 不是解析入参文本。{@code Integer.getInteger} /
 * {@code Long.getLong} 同理, 且属性不存在时返回 {@code null}, 自动拆箱会
 * 抛出 NPE。解析请求文本必须使用本类或 {@code Boolean.parseBoolean} 等真正
 * 的解析方法。</p>
 */
public final class Flags {

    private Flags() {
    }

    /**
     * 把请求中的文本标记严格解析为布尔值。
     * 只有忽略大小写等于 "true" 才返回 true, 其余一切取值 (包括 null)
     * 都按 false 处理 —— 安全默认值, 绝不向系统属性查表。
     */
    public static boolean parseBoolean(String text) {
        return "true".equalsIgnoreCase(text);
    }

    /**
     * 把文本严格解析为 int; 无法解析时返回调用方给定的默认值。
     * 同样不触碰任何系统属性。
     */
    public static int parseInt(String text, int defaultValue) {
        if (text == null || text.isBlank()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }
}
