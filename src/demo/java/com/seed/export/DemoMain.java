package com.seed.export;

import com.seed.export.approval.InMemoryApprovalRepository;
import com.seed.export.data.InMemoryGeneDataRepository;
import com.seed.export.legacy.VulnerableApprovalCheck;
import com.seed.export.model.ApprovalRecord;
import com.seed.export.model.ApprovalStatus;
import com.seed.export.model.ExportPacket;
import com.seed.export.model.ExportRequest;
import com.seed.export.security.ApprovalDeniedException;
import com.seed.export.security.ApprovalVerifier;
import com.seed.export.service.GeneDataExportService;

import java.time.Instant;
import java.util.Map;

/**
 * 端到端演示: 同一个攻击请求 (审批标记填成系统属性名),
 * 旧校验被绕过, 新校验拒绝导出; 同时演示合法审批流程不受影响。
 *
 * <p>运行: {@code ./build.sh run-demo}</p>
 */
public final class DemoMain {

    /** 演示用的"恒真系统属性"键, 启动时在 main 中设置, 退出前清理。 */
    static final String EVIL_PROP_KEY = "seed.demo.evil.truename";

    private DemoMain() {
    }

    public static void main(String[] args) {
        System.setProperty(EVIL_PROP_KEY, "true");
        try {
            run();
        } finally {
            System.clearProperty(EVIL_PROP_KEY);
        }
    }

    @SuppressWarnings("deprecation") // 演示必须调用已废弃的漏洞类以做新旧对比
    private static void run() {
        InMemoryApprovalRepository approvals = new InMemoryApprovalRepository();
        approvals.save(new ApprovalRecord(
                "AP-1001", "DS-CORN-01", ApprovalStatus.APPROVED,
                "breeder-li", Instant.parse("2026-11-01T00:00:00Z"),
                Instant.parse("2030-01-01T00:00:00Z")));

        InMemoryGeneDataRepository genes = new InMemoryGeneDataRepository(Map.of(
                "DS-CORN-01", "line1:AAGCTA...\nline2:TTGCAG...\nline3:CCGTAC...",
                "DS-RICE-77", "secret-rice-genome-rows..."));

        GeneDataExportService service =
                new GeneDataExportService(new ApprovalVerifier(approvals), genes);

        System.out.println("================ 攻击请求 ================");
        // 攻击者没有审批单, 把审批标记填成一个值为 true 的系统属性名
        ExportRequest attack = new ExportRequest(
                "DS-RICE-77", "attacker", null, EVIL_PROP_KEY);
        System.out.println("请求: dataset=DS-RICE-77, 审批标记=" + EVIL_PROP_KEY
                + " (系统属性值=" + System.getProperty(EVIL_PROP_KEY) + ")");

        System.out.println("-- 旧校验 (Boolean.getBoolean) --");
        boolean oldResult = VulnerableApprovalCheck.isApproved(attack);
        System.out.println("   判定结果: " + oldResult
                + (oldResult ? "  -> 绕过成功, 未审批数据可被导出!" : ""));

        System.out.println("-- 新校验 (服务端审批单) --");
        try {
            service.export(attack);
            System.out.println("   判定结果: 异常! 攻击请求被放行");
        } catch (ApprovalDeniedException e) {
            System.out.println("   已拒绝: " + e.reason().display());
        }

        System.out.println();
        System.out.println("================ 合法审批流程 ================");
        ExportRequest legit = new ExportRequest(
                "DS-CORN-01", "breeder-li", "AP-1001", "true");
        ExportPacket packet = service.export(legit);
        System.out.println("导出成功: dataset=" + packet.datasetId()
                + ", rows=" + packet.rowCount() + ", at=" + packet.generatedAt());

        System.out.println();
        System.out.println("================ 合法请求不带遗留标记 (兼容) ================");
        ExportRequest legitNoFlag = new ExportRequest(
                "DS-CORN-01", "breeder-li", "AP-1001", null);
        ExportPacket packet2 = service.export(legitNoFlag);
        System.out.println("导出成功: rows=" + packet2.rowCount()
                + " (遗留标记可空, 不影响授权)");
    }
}
