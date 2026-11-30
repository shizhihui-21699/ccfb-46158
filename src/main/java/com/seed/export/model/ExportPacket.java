package com.seed.export.model;

import java.time.Instant;

/**
 * 导出结果包。
 *
 * @param datasetId   数据集 id
 * @param generatedAt 生成时间
 * @param rowCount    数据行数
 * @param payload     序列化后的导出内容 (演示用)
 */
public record ExportPacket(
        String datasetId,
        Instant generatedAt,
        int rowCount,
        String payload
) {
}
