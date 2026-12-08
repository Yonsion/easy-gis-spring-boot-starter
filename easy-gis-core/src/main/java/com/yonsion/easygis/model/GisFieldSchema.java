package com.yonsion.easygis.model;

/**
 * GIS 图层单个属性列的 Schema 元数据。
 */
public record GisFieldSchema(
        String name,
        String rawType,
        String javaType,
        Integer length,
        Integer precision,
        boolean nullable
) {
    public static GisFieldSchema of(String name, String rawType, Class<?> javaClass) {
        return new GisFieldSchema(name, rawType, javaClass != null ? javaClass.getName() : Object.class.getName(), null, null, true);
    }
}
