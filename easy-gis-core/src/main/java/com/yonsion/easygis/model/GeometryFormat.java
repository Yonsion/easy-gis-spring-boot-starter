package com.yonsion.easygis.model;

/**
 * POJO 或 Map 几何字段的序列化/表示格式。
 */
public enum GeometryFormat {
    /**
     * 根据 Java 字段类型自动适配（JTS Geometry -> JTS，byte[] -> WKB，String -> WKT 或 GeoJSON）。
     */
    AUTO,
    JTS,
    WKT,
    GEO_JSON,
    WKB
}
