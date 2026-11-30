package com.seed.export.security;

import com.seed.export.approval.ApprovalRepository;
import com.seed.export.model.ApprovalRecord;
import com.seed.export.model.ApprovalStatus;
import com.seed.export.model.ExportRequest;
import com.seed.export.util.Flags;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

/**
 * 修复后的导出审批校验器。
 *
 * <h2>修复要点</h2>
 * <ol>
 *   <li><b>授权依据只来自服务端审批单</b>: 凭请求携带的审批单号查
 *       {@link ApprovalRepository}, 校验状态为 APPROVED、数据集匹配且未过期。
 *       请求方无法自行伪造授权结论。</li>
 *   <li><b>请求中的遗留审批标记不再参与授权判定</b>: 它只是一个可空的
 *       header, 仅在存在时与服务端结论做一致性比对 (防御性审计信号);
 *       不一致直接拒绝, 一致或缺失都不改变授权结果。</li>
 *   <li><b>文本解析使用 {@link Flags#parseBoolean(String)}</b>:
 *       严格按文本 "true"/"false" 解析, 绝不使用
 *       {@code Boolean.getBoolean} (那是按名字查系统属性, 见
 *       {@link Flags} 的 javadoc)。</li>
 * </ol>
 *
 * <p>合法的审批流程 (申请 -> 审批通过 -> 持审批单号导出) 行为不变。</p>
 */
public class ApprovalVerifier {

    private final ApprovalRepository approvalRepository;
    private final Clock clock;

    public ApprovalVerifier(ApprovalRepository approvalRepository) {
        this(approvalRepository, Clock.systemUTC());
    }

    public ApprovalVerifier(ApprovalRepository approvalRepository, Clock clock) {
        this.approvalRepository = Objects.requireNonNull(approvalRepository);
        this.clock = Objects.requireNonNull(clock);
    }

    /**
     * 校验导出请求, 通过则返回服务端审批单; 不通过抛出
     * {@link ApprovalDeniedException}。
     */
    public ApprovalRecord verify(ExportRequest request) {
        Objects.requireNonNull(request, "exportRequest");

        // 1) 必须携带审批单号
        String ticketId = request.approvalTicketId();
        if (ticketId == null || ticketId.isBlank()) {
            throw new ApprovalDeniedException(ApprovalDeniedException.Reason.MISSING_TICKET);
        }

        // 2) 审批单必须存在于服务端
        ApprovalRecord record = approvalRepository.findByTicketId(ticketId)
                .orElseThrow(() -> new ApprovalDeniedException(
                        ApprovalDeniedException.Reason.UNKNOWN_TICKET));

        // 3) 状态必须是 APPROVED (PENDING/REJECTED/REVOKED/EXPIRED 一律拒绝)
        if (record.status() != ApprovalStatus.APPROVED) {
            throw new ApprovalDeniedException(ApprovalDeniedException.Reason.NOT_APPROVED);
        }

        // 4) 审批单覆盖的数据集必须与本次导出一致, 防止 A 数据集的审批单用于 B 数据集
        if (!Objects.equals(record.datasetId(), request.datasetId())) {
            throw new ApprovalDeniedException(ApprovalDeniedException.Reason.DATASET_MISMATCH);
        }

        // 5) 审批单必须在有效期内
        Instant now = clock.instant();
        if (record.expiresAt() != null && !now.isBefore(record.expiresAt())) {
            throw new ApprovalDeniedException(ApprovalDeniedException.Reason.EXPIRED);
        }

        // 6) 遗留审批标记仅做一致性校验, 不参与授权:
        //    服务端结论恒为 true (走到这里说明审批已通过), 若请求显式带了
        //    标记却解析为 false, 说明请求与审批结论矛盾, 拒绝并留审计信号。
        if (request.legacyApprovalFlag() != null
                && !Flags.parseBoolean(request.legacyApprovalFlag())) {
            throw new ApprovalDeniedException(
                    ApprovalDeniedException.Reason.LEGACY_FLAG_MISMATCH);
        }

        return record;
    }
}
