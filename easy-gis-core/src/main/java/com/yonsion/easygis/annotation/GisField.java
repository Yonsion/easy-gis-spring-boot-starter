package com.yonsion.easygis.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 将 POJO 属性映射到 GIS 属性字段，支持自定义转换器、日期格式、双向内联字典及 Schema 提示。
 */
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface GisField {

    /**
     * GIS 属性字段名，留空则按属性名或别名自动匹配。
     */
    String value() default "";

    /**
     * 导入阶段可接受的备选 GIS 字段别名列表。
     */
    String[] aliases() default {};

    /**
     * 指定的命名 FieldConverter SPI 转换器名称。
     */
    String converter() default "";

    /**
     * 可选格式模式（如日期格式 "yyyy-MM-dd HH:mm:ss"）。
     */
    String format() default "";

    /**
     * 双向内联字典项，格式为 "gis编码=java文本"，例如 {"1=农用地", "2=建设用地"}。
     */
    String[] dictionary() default {};

    /**
     * 是否在导入与导出时忽略该字段。
     */
    boolean ignore() default false;

    /**
     * Schema 提示：字符串字段最大长度（-1 表示未指定）。
     */
    int length() default -1;

    /**
     * Schema 提示：数值字段精度/小数位（-1 表示未指定）。
     */
    int precision() default -1;

    /**
     * Schema 提示：字段是否允许为空。
     */
    boolean nullable() default true;

    /**
     * 显式导出列排序权重（数值越小越靠前）。
     */
    int order() default Integer.MAX_VALUE;
}
