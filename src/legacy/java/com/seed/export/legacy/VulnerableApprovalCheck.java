package com.seed.export.legacy;

import com.seed.export.model.ExportRequest;

/**
 * <b>【已废弃 — 漏洞复现专用, 禁止用于生产】</b>
 *
 * <p>修复前的审批校验: 直接把请求头里的"审批标记"字符串传给
 * {@code Boolean.getBoolean}。该方法并不解析文本, 而是把入参当作
 * <b>系统属性名</b>去查 {@code System.getProperty(name)}, 再把属性值
 * 解析成布尔。攻击者把标记值填成一个值为 "true" 的系统属性名
 * (例如 {@code file.encoding} 之外, 应用自身 -D 启动的开关,
 * 演示中为 {@code seed.demo.evil.truename}), 校验即被绕过,
 * 未审批的数据被整包导出。</p>
 *
 * <p>该类放在独立的 legacy 源集中, 不打包进生产构件; 保留它仅用于
 * 新旧行为对比演示和扫描器回归。</p>
 */
@Deprecated
public final class VulnerableApprovalCheck {

    private VulnerableApprovalCheck() {
    }

    public static boolean isApproved(ExportRequest request) {
        // 漏洞点: getBoolean 按名字查系统属性, 而不是解析 request 里的文本
        return Boolean.getBoolean(request.legacyApprovalFlag());
    }
}
