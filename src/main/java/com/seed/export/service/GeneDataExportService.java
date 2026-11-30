package com.seed.export.service;

import com.seed.export.config.FeatureFlags;
import com.seed.export.data.GeneDataRepository;
import com.seed.export.model.ApprovalRecord;
import com.seed.export.model.ExportPacket;
import com.seed.export.model.ExportRequest;
import com.seed.export.security.ApprovalVerifier;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

/**
 * 品种基因数据导出服务入口。
 * 导出前必须先通过 {@link ApprovalVerifier} 的服务端审批校验。
 */
public class GeneDataExportService {

    private final ApprovalVerifier approvalVerifier;
    private final GeneDataRepository geneDataRepository;
    private final Clock clock;

    public GeneDataExportService(ApprovalVerifier approvalVerifier,
                                 GeneDataRepository geneDataRepository) {
        this(approvalVerifier, geneDataRepository, Clock.systemUTC());
    }

    public GeneDataExportService(ApprovalVerifier approvalVerifier,
                                 GeneDataRepository geneDataRepository,
                                 Clock clock) {
        this.approvalVerifier = Objects.requireNonNull(approvalVerifier);
        this.geneDataRepository = Objects.requireNonNull(geneDataRepository);
        this.clock = Objects.requireNonNull(clock);
    }

    /**
     * 导出基因数据。未通过审批校验时抛出
     * {@link com.seed.export.security.ApprovalDeniedException}, 不会产生数据包。
     */
    public ExportPacket export(ExportRequest request) {
        Objects.requireNonNull(request, "exportRequest");

        // 授权闸门: 不通过直接抛异常, 后面的数据读取与打包代码不会执行
        ApprovalRecord record = approvalVerifier.verify(request);

        Instant generatedAt = clock.instant();
        String payload = geneDataRepository.dump(request.datasetId());
        int rowCount = geneDataRepository.countRows(request.datasetId());

        if (FeatureFlags.auditLogEnabled()) {
            // 真实环境这里写审计日志; 演示用标准输出代替
            System.out.printf(
                    "[AUDIT] dataset=%s ticket=%s applicant=%s rows=%d at=%s%n",
                    request.datasetId(), record.ticketId(), request.requestedBy(),
                    rowCount, generatedAt);
        }

        return new ExportPacket(request.datasetId(), generatedAt, rowCount, payload);
    }
}
