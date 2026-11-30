package com.seed.export.security;

/**
 * 审批校验失败时抛出。异常信息只描述失败类别, 不回显内部审批单号等细节。
 */
public class ApprovalDeniedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public enum Reason {
        MISSING_TICKET("缺少审批单号"),
        UNKNOWN_TICKET("审批单不存在"),
        NOT_APPROVED("审批单未通过"),
        DATASET_MISMATCH("审批单与导出数据集不匹配"),
        EXPIRED("审批单已过期"),
        LEGACY_FLAG_MISMATCH("请求中的审批标记与服务端审批结论不一致");

        private final String display;

        Reason(String display) {
            this.display = display;
        }

        public String display() {
            return display;
        }
    }

    private final Reason reason;

    public ApprovalDeniedException(Reason reason) {
        super(reason.display());
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
