package com.seed.scanner;

/**
 * 一条扫描发现。
 *
 * @param relativePath 相对扫描根的源文件路径
 * @param line         1-based 行号
 * @param api          被误用的方法全名, 如 java.lang.Boolean.getBoolean
 * @param level        污点分级
 * @param keySnippet   键名参数的源码片段 (截断)
 * @param reason       判定理由 (含污点来源说明)
 */
public record Finding(
        String relativePath,
        long line,
        String api,
        TaintLevel level,
        String keySnippet,
        String reason
) {

    public String toJson() {
        return "{"
                + "\"file\":\"" + Json.escape(relativePath) + "\","
                + "\"line\":" + line + ","
                + "\"api\":\"" + Json.escape(api) + "\","
                + "\"severity\":\"" + level.name() + "\","
                + "\"keyExpression\":\"" + Json.escape(keySnippet) + "\","
                + "\"reason\":\"" + Json.escape(reason) + "\""
                + "}";
    }
}
