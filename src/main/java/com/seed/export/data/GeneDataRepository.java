package com.seed.export.data;

/** 基因数据仓储。 */
public interface GeneDataRepository {

    /** 数据集行数。 */
    int countRows(String datasetId);

    /** 序列化导出数据集内容 (演示实现)。 */
    String dump(String datasetId);
}
