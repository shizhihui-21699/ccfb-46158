package com.seed.export.model;

import java.time.Instant;

/**
 * 服务端留存的审批单记录。审批结论由审批系统在服务端落库,
 * 导出服务只能凭审批单号查询, 不接受请求方自行声明的"审批通过标记"。
 *
 * @param ticketId    审批单号
 * @param datasetId   审批覆盖的数据集 id, 必须与导出请求一致
 * @param status      审批状态
 * @param requestedBy 申请人
 * @param approvedAt  审批通过时间 (未通过时为 null)
 * @param expiresAt   审批单失效时间, null 表示长期有效
 */
public record ApprovalRecord(
        String ticketId,
        String datasetId,
        ApprovalStatus status,
        String requestedBy,
        Instant approvedAt,
        Instant expiresAt
) {
}
