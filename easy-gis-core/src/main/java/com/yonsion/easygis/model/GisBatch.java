package com.yonsion.easygis.model;

import java.util.List;

/**
 * 流式导入过程中单次回调吐出的已映射数据批次。
 */
public record GisBatch<T>(
        String layerName,
        int batchIndex,
        List<T> records
) {
    public GisBatch {
        records = records == null ? List.of() : List.copyOf(records);
    }

    public int size() {
        return records.size();
    }

    public boolean isEmpty() {
        return records.isEmpty();
    }
}
