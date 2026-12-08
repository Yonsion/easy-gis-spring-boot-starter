package com.yonsion.easygis.storage.jdbc;

/**
 * 空间数据库 SQL 方言 SPI（首批内置 PostGIS 与 MySQL 8 Spatial，便于后续扩展达梦 / 人大金仓 / Oracle）。
 */
public interface SpatialSqlDialect {

    /**
     * 方言唯一名称（如 "postgis"、"mysql8"）。
     */
    String name();

    /**
     * 判断当前方言是否匹配 JDBC {@code DatabaseMetaData.getDatabaseProductName()}。
     */
    boolean supports(String databaseProductName);

    /**
     * 生成写入 WKB 几何参数的 SQL 表达式占位符（含单个 {@code ?} 占位符）。
     */
    String geometryWriteExpression(int srid);

    /**
     * 生成将空间列读取为标准 WKB 二进制字节流的 SQL 投影表达式。
     */
    String geometryReadExpression(String geometryColumn);

    /**
     * 构造批量写入/Upsert SQL 语句（参数顺序：所有属性列依次排列，若有几何列则位于最后一个参数）。
     */
    String buildUpsertSql(SpatialTableSchema schema, UpsertStrategy strategy);

    /**
     * 构造分页查询 SQL（用于流式导出拉取空间表数据）。
     */
    String buildSelectPageSql(String baseSql, int offset, int limit);
}
