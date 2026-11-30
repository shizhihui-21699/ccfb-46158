package com.seed.export.model;

/**
 * 审批单的生命周期状态。
 * 只有 {@link #APPROVED} 状态可以作为导出授权依据。
 */
public enum ApprovalStatus {
    PENDING,
    APPROVED,
    REJECTED,
    REVOKED,
    EXPIRED
}
