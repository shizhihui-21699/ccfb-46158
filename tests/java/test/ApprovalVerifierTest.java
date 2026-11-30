package test;

import com.seed.export.approval.InMemoryApprovalRepository;
import com.seed.export.model.ApprovalRecord;
import com.seed.export.model.ApprovalStatus;
import com.seed.export.model.ExportRequest;
import com.seed.export.security.ApprovalDeniedException;
import com.seed.export.security.ApprovalVerifier;
import com.seed.export.util.Flags;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

/** 修复后审批校验器的行为测试, 覆盖合法流程与全部拒绝路径。 */
public class ApprovalVerifierTest {

    private final Asserts asserts;
    private final Instant now = Instant.parse("2026-12-01T08:00:00Z");
    private final Clock fixedClock = Clock.fixed(now, ZoneOffset.UTC);

    public ApprovalVerifierTest(Asserts asserts) {
        this.asserts = asserts;
    }

    public void run() {
        InMemoryApprovalRepository repo = new InMemoryApprovalRepository();
        repo.save(new ApprovalRecord("AP-OK", "DS-1", ApprovalStatus.APPROVED,
                "u1", now.minusSeconds(3600), now.plusSeconds(3600)));
        repo.save(new ApprovalRecord("AP-PENDING", "DS-1", ApprovalStatus.PENDING,
                "u1", null, null));
        repo.save(new ApprovalRecord("AP-REJECTED", "DS-1", ApprovalStatus.REJECTED,
                "u1", null, null));
        repo.save(new ApprovalRecord("AP-REVOKED", "DS-1", ApprovalStatus.REVOKED,
                "u1", now.minusSeconds(7200), null));
        repo.save(new ApprovalRecord("AP-EXPIRED", "DS-1", ApprovalStatus.APPROVED,
                "u1", now.minusSeconds(7200), now.minusSeconds(10)));
        repo.save(new ApprovalRecord("AP-OTHER", "DS-2", ApprovalStatus.APPROVED,
                "u1", now.minusSeconds(3600), now.plusSeconds(3600)));

        ApprovalVerifier verifier = new ApprovalVerifier(repo, fixedClock);

        asserts.check("合法: 有效审批单 + 标记 true, 通过", () -> {
            ExportRequest req = new ExportRequest("DS-1", "u1", "AP-OK", "true");
            asserts.assertEquals(verifier.verify(req).ticketId(), "AP-OK",
                    "应返回审批单");
        });

        asserts.check("合法: 有效审批单 + 不带遗留标记, 通过 (向后兼容)", () -> {
            ExportRequest req = new ExportRequest("DS-1", "u1", "AP-OK", null);
            asserts.assertEquals(verifier.verify(req).ticketId(), "AP-OK",
                    "遗留标记可空");
        });

        asserts.check("合法: 标记 TRUE (大小写不敏感文本解析), 通过", () -> {
            ExportRequest req = new ExportRequest("DS-1", "u1", "AP-OK", "TRUE");
            asserts.assertEquals(verifier.verify(req).ticketId(), "AP-OK",
                    "严格文本解析应接受 TRUE");
        });

        asserts.check("拒绝: 缺少审批单号", () -> {
            ExportRequest req = new ExportRequest("DS-1", "u1", null, "true");
            asserts.expectThrows(ApprovalDeniedException.class,
                    () -> verifier.verify(req), "无审批单必须拒绝");
        });

        asserts.check("拒绝: 空白审批单号", () -> {
            ExportRequest req = new ExportRequest("DS-1", "u1", "  ", "true");
            asserts.expectThrows(ApprovalDeniedException.class,
                    () -> verifier.verify(req), "空白单号必须拒绝");
        });

        asserts.check("拒绝: 审批单不存在", () -> {
            ExportRequest req = new ExportRequest("DS-1", "u1", "AP-404", "true");
            asserts.expectThrows(ApprovalDeniedException.class,
                    () -> verifier.verify(req), "伪造单号必须拒绝");
        });

        asserts.check("拒绝: PENDING 状态", () -> {
            ExportRequest req = new ExportRequest("DS-1", "u1", "AP-PENDING", "true");
            asserts.expectThrows(ApprovalDeniedException.class,
                    () -> verifier.verify(req), "待审批必须拒绝");
        });

        asserts.check("拒绝: REJECTED 状态", () -> {
            ExportRequest req = new ExportRequest("DS-1", "u1", "AP-REJECTED", "true");
            asserts.expectThrows(ApprovalDeniedException.class,
                    () -> verifier.verify(req), "已驳回必须拒绝");
        });

        asserts.check("拒绝: REVOKED 状态", () -> {
            ExportRequest req = new ExportRequest("DS-1", "u1", "AP-REVOKED", "true");
            asserts.expectThrows(ApprovalDeniedException.class,
                    () -> verifier.verify(req), "已撤销必须拒绝");
        });

        asserts.check("拒绝: 审批单过期", () -> {
            ExportRequest req = new ExportRequest("DS-1", "u1", "AP-EXPIRED", "true");
            asserts.expectThrows(ApprovalDeniedException.class,
                    () -> verifier.verify(req), "过期审批单必须拒绝");
        });

        asserts.check("拒绝: 审批单与数据集不匹配", () -> {
            ExportRequest req = new ExportRequest("DS-1", "u1", "AP-OTHER", "true");
            asserts.expectThrows(ApprovalDeniedException.class,
                    () -> verifier.verify(req), "跨数据集使用审批单必须拒绝");
        });

        asserts.check("拒绝: 审批通过但遗留标记显式声明 false (一致性闸门)", () -> {
            ExportRequest req = new ExportRequest("DS-1", "u1", "AP-OK", "false");
            asserts.expectThrows(ApprovalDeniedException.class,
                    () -> verifier.verify(req), "矛盾请求必须拒绝");
        });

        asserts.check("拒绝原因分类正确", () -> {
            try {
                verifier.verify(new ExportRequest("DS-1", "u1", "AP-404", "true"));
                throw new AssertionError("应抛异常");
            } catch (ApprovalDeniedException e) {
                asserts.assertEquals(e.reason(),
                        ApprovalDeniedException.Reason.UNKNOWN_TICKET, "原因枚举");
            }
        });

        asserts.check("Flags.parseBoolean 严格文本语义, 不查系统属性", () -> {
            // 即使存在同名系统属性, 文本 "true" 才为 true; 任意其他文本一律 false
            System.setProperty("true", "true");
            try {
                asserts.assertTrue(Flags.parseBoolean("true"), "true 文本");
                asserts.assertFalse(Flags.parseBoolean("false"), "false 文本");
                asserts.assertFalse(Flags.parseBoolean("java.version"),
                        "属性名字符串必须按文本处理为 false, 而不是查属性");
                asserts.assertFalse(Flags.parseBoolean(null), "null 安全默认 false");
                asserts.assertFalse(Flags.parseBoolean(" yes "), "非 true 文本为 false");
            } finally {
                System.clearProperty("true");
            }
        });

        asserts.check("Flags.parseInt 异常输入回退默认值", () -> {
            asserts.assertEquals(Flags.parseInt("42", 7), 42, "正常解析");
            asserts.assertEquals(Flags.parseInt("not-a-number", 7), 7, "非法输入回退");
            asserts.assertEquals(Flags.parseInt(null, 7), 7, "null 回退");
        });
    }
}
