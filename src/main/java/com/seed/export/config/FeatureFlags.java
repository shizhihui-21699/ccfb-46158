package com.seed.export.config;

/**
 * 服务端特性开关。键名全部为编译期常量字符串, 读取的是运维在启动参数
 * (-Dseed.export.audit=true) 中设置的系统属性 —— 这是
 * {@code Boolean.getBoolean} 的合法用法: 键名不受任何请求输入影响。
 *
 * <p>扫描器对这类"字面量/常量键名"调用判定为 SAFE, 不会误报。</p>
 */
public final class FeatureFlags {

    /** 是否开启导出审计日志。 */
    public static final String AUDIT_LOG_ENABLED_KEY = "seed.export.audit.enabled";

    /** 导出批次大小的属性键, 缺失时回退到 500。 */
    public static final String BATCH_SIZE_KEY = "seed.export.batch.size";
    private static final int DEFAULT_BATCH_SIZE = 500;

    private FeatureFlags() {
    }

    public static boolean auditLogEnabled() {
        // 合法: 键名是固定字面量, 攻击者无法控制
        return Boolean.getBoolean(AUDIT_LOG_ENABLED_KEY);
    }

    public static int batchSize() {
        // 合法: 键名是固定字面量, 且显式处理属性缺失的 null 情况
        Integer value = Integer.getInteger(BATCH_SIZE_KEY);
        return value == null ? DEFAULT_BATCH_SIZE : value;
    }
}
