package com.yonsion.easygis.model;

/**
 * Shapefile DBF 字段名 10 字节上限治理策略。
 */
public enum ShpFieldNameStrategy {
    /**
     * 按目标 DBF 字符集安全截断并自动加后缀去重，同时在 WriteResult.fieldNameMapping() 中返回完整映射表。
     */
    AUTO_TRUNCATE_DEDUP,
    /**
     * 任何导出字段名在目标 DBF 字符集下超过 10 字节时直接抛出异常。
     */
    STRICT
}
