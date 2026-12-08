package com.yonsion.easygis.storage.jdbc;

import java.util.List;

/**
 * 空间数据库表结构描述，供 {@link SpatialSqlDialect} 生成精确的 Upsert 与空间查询 SQL。
 */
public record SpatialTableSchema(
        String tableName,
        String geometryColumn,
        int srid,
        List<String> attributeColumns,
        List<String> conflictKeys
) {
    public SpatialTableSchema {
        attributeColumns = attributeColumns == null ? List.of() : List.copyOf(attributeColumns);
        conflictKeys = conflictKeys == null ? List.of() : List.copyOf(conflictKeys);
    }
}
