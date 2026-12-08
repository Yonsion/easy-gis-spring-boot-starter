package com.yonsion.easygis.model;

import java.util.Map;

/**
 * GIS 流式导入执行完毕后的汇总结果。
 */
public record ReadResult(
        GisFormat format,
        long totalReadCount,
        long filteredOutCount,
        long successCount,
        long errorCount,
        boolean cancelled,
        Map<String, Long> layerSuccessCounts,
        ProcessErrorReport errorReport
) {
    public ReadResult {
        layerSuccessCounts = layerSuccessCounts == null ? Map.of() : Map.copyOf(layerSuccessCounts);
    }
}
