package com.seed.export.approval;

import com.seed.export.model.ApprovalRecord;

import java.util.Optional;

/**
 * 审批单存储。生产实现走审批系统的服务端接口/数据库,
 * 内存实现仅用于演示与测试。
 */
public interface ApprovalRepository {

    Optional<ApprovalRecord> findByTicketId(String ticketId);
}
