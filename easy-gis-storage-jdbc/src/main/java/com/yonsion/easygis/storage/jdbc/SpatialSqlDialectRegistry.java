package com.yonsion.easygis.storage.jdbc;

import com.yonsion.easygis.exception.EasyGisException;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * 空间 SQL 方言注册表，内置 PostGIS 与 MySQL 8 方言并支持注册扩展方言。
 */
public class SpatialSqlDialectRegistry {

    private final List<SpatialSqlDialect> dialects = new ArrayList<>();

    public SpatialSqlDialectRegistry() {
        register(new PostgisSpatialSqlDialect());
        register(new Mysql8SpatialSqlDialect());
    }

    public SpatialSqlDialectRegistry(List<SpatialSqlDialect> extraDialects) {
        this();
        if (extraDialects != null) {
            for (SpatialSqlDialect d : extraDialects) {
                register(d);
            }
        }
    }

    public final void register(SpatialSqlDialect dialect) {
        if (dialect != null) {
            dialects.removeIf(d -> d.name().equalsIgnoreCase(dialect.name()));
            dialects.add(0, dialect);
        }
    }

    public SpatialSqlDialect detect(DataSource dataSource) {
        try (Connection conn = dataSource.getConnection()) {
            String product = conn.getMetaData().getDatabaseProductName();
            return resolveByProduct(product);
        } catch (SQLException e) {
            throw new EasyGisException("自动探测数据库方言失败: " + e.getMessage(), e);
        }
    }

    public SpatialSqlDialect resolveByProduct(String databaseProductName) {
        return dialects.stream()
                .filter(d -> d.supports(databaseProductName))
                .findFirst()
                .orElseThrow(() -> new EasyGisException("未找到匹配数据库 '" + databaseProductName + "' 的 SpatialSqlDialect 实现"));
    }

    public SpatialSqlDialect getByName(String name) {
        return dialects.stream()
                .filter(d -> d.name().equalsIgnoreCase(name))
                .findFirst()
                .orElseThrow(() -> new EasyGisException("未找到指定名称的 SpatialSqlDialect: " + name));
    }
}
