package com.yonsion.easygis.model;

import java.nio.file.Path;
import java.util.Map;

/**
 * GIS 流式导出执行完毕后的汇总结果，包含各图层的 {@code fieldNameMapping}（如 Shapefile 10 字节字段名截断对照表）。
 */
public record WriteResult(
        GisFormat format,
        Path outputPath,
        long totalSubmittedCount,
        long successCount,
        long errorCount,
        boolean cancelled,
        Map<String, Long> layerSuccessCounts,
        Map<String, Map<String, String>> fieldNameMapping,
        ProcessErrorReport errorReport
) {
    public WriteResult {
        layerSuccessCounts = layerSuccessCounts == null ? Map.of() : Map.copyOf(layerSuccessCounts);
        fieldNameMapping = fieldNameMapping == null ? Map.of() : Map.copyOf(fieldNameMapping);
    }
}
