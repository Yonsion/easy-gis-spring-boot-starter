package com.yonsion.easygis.storage.jdbc;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * MySQL 8 Spatial 空间 SQL 方言实现（强制 {@code axis-order=long-lat} 经度在前轴序，与核心 CRS 策略一致）。
 */
public class Mysql8SpatialSqlDialect implements SpatialSqlDialect {

    public static final String NAME = "mysql8";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public boolean supports(String databaseProductName) {
        if (databaseProductName == null) {
            return false;
        }
        String lower = databaseProductName.toLowerCase(Locale.ROOT);
        return lower.contains("mysql") || lower.contains("mariadb");
    }

    @Override
    public String geometryWriteExpression(int srid) {
        return srid > 0
                ? "ST_GeomFromWKB(?, " + srid + ", 'axis-order=long-lat')"
                : "ST_GeomFromWKB(?)";
    }

    @Override
    public String geometryReadExpression(String geometryColumn) {
        return "ST_AsWKB(" + geometryColumn + ", 'axis-order=long-lat')";
    }

    @Override
    public String buildUpsertSql(SpatialTableSchema schema, UpsertStrategy strategy) {
        List<String> allCols = new ArrayList<>(schema.attributeColumns());
        List<String> placeholders = new ArrayList<>();
        for (int i = 0; i < schema.attributeColumns().size(); i++) {
            placeholders.add("?");
        }
        boolean hasGeom = schema.geometryColumn() != null && !schema.geometryColumn().isBlank();
        if (hasGeom) {
            allCols.add(schema.geometryColumn());
            placeholders.add(geometryWriteExpression(schema.srid()));
        }

        UpsertStrategy effective = strategy != null ? strategy : UpsertStrategy.ERROR;
        String insertHead = (effective == UpsertStrategy.SKIP) ? "INSERT IGNORE INTO " : "INSERT INTO ";
        StringBuilder sql = new StringBuilder();
        sql.append(insertHead).append(schema.tableName())
                .append(" (").append(String.join(", ", allCols)).append(")")
                .append(" VALUES (").append(String.join(", ", placeholders)).append(")");

        if (effective == UpsertStrategy.OVERWRITE) {
            List<String> updateCols = allCols.stream()
                    .filter(col -> schema.conflictKeys().stream().noneMatch(k -> k.equalsIgnoreCase(col)))
                    .toList();
            if (!updateCols.isEmpty()) {
                // 采用 MySQL 8.0.19+ 推荐的行别名语法（替代已废弃的 VALUES(col)）
                String setClause = updateCols.stream()
                        .map(c -> c + " = new_row." + c)
                        .collect(Collectors.joining(", "));
                sql.append(" AS new_row ON DUPLICATE KEY UPDATE ").append(setClause);
            }
        }
        return sql.toString();
    }

    @Override
    public String buildSelectPageSql(String baseSql, int offset, int limit) {
        return baseSql + " LIMIT " + offset + ", " + limit;
    }
}
