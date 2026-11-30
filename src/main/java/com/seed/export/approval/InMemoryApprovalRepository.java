package com.seed.export.approval;

import com.seed.export.model.ApprovalRecord;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 内存版审批单仓储 (演示/测试用)。
 */
public class InMemoryApprovalRepository implements ApprovalRepository {

    private final Map<String, ApprovalRecord> store = new ConcurrentHashMap<>();

    public void save(ApprovalRecord record) {
        store.put(record.ticketId(), record);
    }

    @Override
    public Optional<ApprovalRecord> findByTicketId(String ticketId) {
        if (ticketId == null || ticketId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(store.get(ticketId));
    }
}
