package com.yonsion.easygis.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记 POJO 的主键/Upsert 冲突键属性（供 storage-jdbc 等存储模块自动识别）。
 */
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface GisId {

    /**
     * 可选字段/列名覆盖。
     */
    String value() default "";
}
