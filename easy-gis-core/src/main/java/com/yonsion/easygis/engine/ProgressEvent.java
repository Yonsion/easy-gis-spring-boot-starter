package com.yonsion.easygis.engine;

/**
 * 流式导入/导出过程中的进度事件快照。
 */
public record ProgressEvent(
        String layerName,
        long processedCount,
        long successCount,
        long errorCount,
        long totalEstimate
) {
}
