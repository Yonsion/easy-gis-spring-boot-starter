package com.yonsion.easygis.annotation;

import com.yonsion.easygis.model.GeometryFormat;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记 GIS POJO 中的几何属性字段，原生支持 JTS Geometry（含子类）、WKT String、GeoJSON String 与 WKB byte[] 双向互转。
 */
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface GisGeometry {

    /**
     * 可选几何列名（如 "geom"、"the_geom"、"Shape"）。
     */
    String value() default "";

    /**
     * 可选几何 EPSG SRID（0 表示未指定）。
     */
    int srid() default 0;

    /**
     * 字符串或字节数组几何字段的表示格式。
     */
    GeometryFormat format() default GeometryFormat.AUTO;
}
