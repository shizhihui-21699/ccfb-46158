package com.seed.export.model;

/**
 * 基因数据导出请求。
 *
 * @param datasetId          申请导出的数据集 id
 * @param requestedBy        申请人
 * @param approvalTicketId   审批单号: 修复后唯一的授权凭证, 由服务端审批系统核验
 * @param legacyApprovalFlag 遗留接口的审批标记头 (可选): 仅做一致性校验,
 *                           永远不参与授权判定。修复前该字段被
 *                           {@code Boolean.getBoolean(...)} 误用而成为绕过点。
 */
public record ExportRequest(
        String datasetId,
        String requestedBy,
        String approvalTicketId,
        String legacyApprovalFlag
) {
}
