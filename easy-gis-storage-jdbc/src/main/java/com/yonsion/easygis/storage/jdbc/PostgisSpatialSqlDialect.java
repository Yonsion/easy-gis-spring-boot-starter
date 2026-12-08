package com.yonsion.easygis.storage.jdbc;

import com.yonsion.easygis.exception.EasyGisException;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * PostGIS（PostgreSQL）空间 SQL 方言实现。
 */
public class PostgisSpatialSqlDialect implements SpatialSqlDialect {

    public static final String NAME = "postgis";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public boolean supports(String databaseProductName) {
        return databaseProductName != null
                && databaseProductName.toLowerCase(Locale.ROOT).contains("postgresql");
    }

    @Override
    public String geometryWriteExpression(int srid) {
        return srid > 0
                ? "ST_SetSRID(ST_GeomFromWKB(?), " + srid + ")"
                : "ST_GeomFromWKB(?)";
    }

    @Override
    public String geometryReadExpression(String geometryColumn) {
        return "ST_AsBinary(" + geometryColumn + ")";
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

        StringBuilder sql = new StringBuilder();
        sql.append("INSERT INTO ").append(schema.tableName())
                .append(" (").append(String.join(", ", allCols)).append(")")
                .append(" VALUES (").append(String.join(", ", placeholders)).append(")");

        UpsertStrategy effective = strategy != null ? strategy : UpsertStrategy.ERROR;
        if (effective == UpsertStrategy.ERROR) {
            return sql.toString();
        }
        if (schema.conflictKeys().isEmpty()) {
            throw new EasyGisException("PostGIS Upsert 策略 " + effective + " 需要通过 @GisId 或 JdbcWriteOptions 指定冲突键");
        }
        String conflictClause = String.join(", ", schema.conflictKeys());
        if (effective == UpsertStrategy.SKIP) {
            sql.append(" ON CONFLICT (").append(conflictClause).append(") DO NOTHING");
        } else if (effective == UpsertStrategy.OVERWRITE) {
            List<String> updateCols = allCols.stream()
                    .filter(col -> schema.conflictKeys().stream().noneMatch(k -> k.equalsIgnoreCase(col)))
                    .toList();
            if (updateCols.isEmpty()) {
                sql.append(" ON CONFLICT (").append(conflictClause).append(") DO NOTHING");
            } else {
                String setClause = updateCols.stream()
                        .map(c -> c + " = EXCLUDED." + c)
                        .collect(Collectors.joining(", "));
                sql.append(" ON CONFLICT (").append(conflictClause).append(") DO UPDATE SET ").append(setClause);
            }
        }
        return sql.toString();
    }

    @Override
    public String buildSelectPageSql(String baseSql, int offset, int limit) {
        return baseSql + " LIMIT " + limit + " OFFSET " + offset;
    }
}
