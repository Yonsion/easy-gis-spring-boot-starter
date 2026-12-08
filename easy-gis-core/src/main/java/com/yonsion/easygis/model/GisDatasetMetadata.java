package com.yonsion.easygis.model;

import java.util.List;
import java.util.Optional;

/**
 * {@code EasyGis.metadata(source).preview()} 返回的数据集级元数据汇总。
 */
public record GisDatasetMetadata(
        GisFormat format,
        String sourceName,
        List<GisLayerMetadata> layers
) {
    public GisDatasetMetadata {
        layers = layers == null ? List.of() : List.copyOf(layers);
    }

    public Optional<GisLayerMetadata> findLayer(String layerName) {
        if (layerName == null || layerName.isBlank()) {
            return layers.isEmpty() ? Optional.empty() : Optional.of(layers.get(0));
        }
        return layers.stream()
                .filter(l -> l.layerName().equalsIgnoreCase(layerName))
                .findFirst();
    }
}
