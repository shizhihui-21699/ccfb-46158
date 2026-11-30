package com.seed.export.data;

import java.util.Map;

/**
 * 内存版基因数据仓储 (演示用)。
 */
public class InMemoryGeneDataRepository implements GeneDataRepository {

    private final Map<String, String> datasets;

    public InMemoryGeneDataRepository(Map<String, String> datasets) {
        this.datasets = Map.copyOf(datasets);
    }

    @Override
    public int countRows(String datasetId) {
        String payload = datasets.get(datasetId);
        if (payload == null || payload.isEmpty()) {
            return 0;
        }
        return (int) payload.lines().count();
    }

    @Override
    public String dump(String datasetId) {
        return datasets.getOrDefault(datasetId, "");
    }
}
