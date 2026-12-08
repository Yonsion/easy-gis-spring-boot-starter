package com.yonsion.easygis.driver;

import org.locationtech.jts.geom.Geometry;

import java.nio.charset.Charset;
import java.util.List;

/**
 * 写入单个图层时传递给驱动的 Schema 描述。
 */
public record LayerWriteSchema(
        String layerName,
        String geometryColumn,
        Class<? extends Geometry> geometryType,
        Integer srid,
        String crsWkt,
        Charset charset,
        List<FieldDef> fields
) {
    public LayerWriteSchema {
        fields = fields == null ? List.of() : List.copyOf(fields);
    }

    /**
     * 单个导出属性列定义。
     */
    public record FieldDef(
            String name,
            Class<?> javaType,
            Integer length,
            Integer precision,
            boolean nullable
    ) {
    }
}
