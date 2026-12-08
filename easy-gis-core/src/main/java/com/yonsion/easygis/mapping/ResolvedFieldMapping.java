package com.yonsion.easygis.mapping;

import com.yonsion.easygis.model.GeometryFormat;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;

/**
 * 经过四级优先级合并后的单字段映射元数据。
 */
public record ResolvedFieldMapping(
        String javaProperty,
        Field javaField,
        Class<?> javaType,
        String gisField,
        List<String> aliases,
        String converterName,
        String format,
        Map<String, String> dictionary,
        boolean ignore,
        boolean geometry,
        GeometryFormat geometryFormat,
        Integer geometrySrid,
        boolean id,
        Integer length,
        Integer precision,
        boolean nullable,
        int order
) {
    public ResolvedFieldMapping {
        aliases = aliases == null ? List.of() : List.copyOf(aliases);
        dictionary = dictionary == null ? Map.of() : Map.copyOf(dictionary);
        geometryFormat = geometryFormat == null ? GeometryFormat.AUTO : geometryFormat;
    }
}
