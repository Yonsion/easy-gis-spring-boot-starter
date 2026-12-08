package com.yonsion.easygis.storage.jdbc;

/**
 * JDBC 批量入库主键/冲突键冲突策略。
 */
public enum UpsertStrategy {
    /**
     * 遇冲突报错（标准 INSERT）。
     */
    ERROR,
    /**
     * 遇冲突跳过（PostGIS ON CONFLICT DO NOTHING / MySQL INSERT IGNORE）。
     */
    SKIP,
    /**
     * 遇冲突覆盖更新（PostGIS ON CONFLICT DO UPDATE / MySQL ON DUPLICATE KEY UPDATE）。
     */
    OVERWRITE
}
