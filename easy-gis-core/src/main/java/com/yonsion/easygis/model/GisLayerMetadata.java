package com.yonsion.easygis.model;

import java.util.List;

/**
 * 单个 GIS 图层的预览元数据（供前端动态字段映射 UI 展示）。
 */
public record GisLayerMetadata(
        String layerName,
        String geometryColumn,
        String geometryType,
        long featureCount,
        BoundingBox extent,
        CrsInfo crs,
        List<GisFieldSchema> fields
) {
    public GisLayerMetadata {
        fields = fields == null ? List.of() : List.copyOf(fields);
    }
}
