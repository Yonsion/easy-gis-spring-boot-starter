package com.yonsion.easygis.mapping;

import java.util.List;
import java.util.Optional;

/**
 * 经过四级优先级解析后的图层级映射方案。
 */
public record ResolvedLayerMapping(
        String layerName,
        Class<?> targetType,
        boolean mapMode,
        String geometryColumn,
        Integer defaultSourceSrid,
        Integer targetSrid,
        String charset,
        ResolvedFieldMapping geometryField,
        List<ResolvedFieldMapping> attributeFields,
        List<ResolvedFieldMapping> idFields
) {
    public ResolvedLayerMapping {
        attributeFields = attributeFields == null ? List.of() : List.copyOf(attributeFields);
        idFields = idFields == null ? List.of() : List.copyOf(idFields);
    }

    public Optional<ResolvedFieldMapping> findByJavaProperty(String property) {
        if (geometryField != null && geometryField.javaProperty().equals(property)) {
            return Optional.of(geometryField);
        }
        return attributeFields.stream()
                .filter(f -> f.javaProperty().equals(property))
                .findFirst();
    }
}
