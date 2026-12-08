package com.yonsion.easygis.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 将 POJO 类映射到 GIS 图层/表，并可声明默认 SRID 与字符编码。
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface GisTable {

    /**
     * 目标或源图层名称，留空则取首个图层或按类名推断。
     */
    String layer() default "";

    /**
     * 该实体几何字段的默认 EPSG SRID（0 表示未指定）。
     */
    int srid() default 0;

    /**
     * 首选字符编码（如 "UTF-8"、"GBK"），留空则使用引擎默认编码。
     */
    String charset() default "";
}
