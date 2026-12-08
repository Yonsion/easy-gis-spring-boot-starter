package com.yonsion.easygis.storage.jdbc;

import com.yonsion.easygis.mapping.MappingConfig;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * {@link JdbcBatchSupplier} 空间表分页流式读出配置参数。
 */
public final class JdbcReadOptions {

    private final String tableName;
    private final String customSql;
    private final List<String> attributeColumns;
    private final String geometryColumn;
    private final String whereClause;
    private final String orderBy;
    private final int srid;
    private final int pageSize;
    private final MappingConfig mappingConfig;
    private final SpatialSqlDialect dialect;

    private JdbcReadOptions(Builder builder) {
        this.tableName = builder.tableName;
        this.customSql = builder.customSql;
        this.attributeColumns = List.copyOf(builder.attributeColumns);
        this.geometryColumn = builder.geometryColumn;
        this.whereClause = builder.whereClause;
        this.orderBy = builder.orderBy;
        this.srid = builder.srid;
        this.pageSize = Math.max(1, builder.pageSize);
        this.mappingConfig = builder.mappingConfig;
        this.dialect = builder.dialect;
    }

    public static Builder builder(String tableName) {
        return new Builder(tableName);
    }

    public String getTableName() {
        return tableName;
    }

    public String getCustomSql() {
        return customSql;
    }

    public List<String> getAttributeColumns() {
        return attributeColumns;
    }

    public String getGeometryColumn() {
        return geometryColumn;
    }

    public String getWhereClause() {
        return whereClause;
    }

    public String getOrderBy() {
        return orderBy;
    }

    public int getSrid() {
        return srid;
    }

    public int getPageSize() {
        return pageSize;
    }

    public MappingConfig getMappingConfig() {
        return mappingConfig;
    }

    public SpatialSqlDialect getDialect() {
        return dialect;
    }

    public static final class Builder {
        private final String tableName;
        private String customSql;
        private List<String> attributeColumns = new ArrayList<>();
        private String geometryColumn = "geom";
        private String whereClause;
        private String orderBy;
        private int srid = 0;
        private int pageSize = 1000;
        private MappingConfig mappingConfig;
        private SpatialSqlDialect dialect;

        public Builder(String tableName) {
            this.tableName = tableName;
        }

        public Builder customSql(String customSql) {
            this.customSql = customSql;
            return this;
        }

        public Builder attributeColumns(String... columns) {
            this.attributeColumns = columns != null ? new ArrayList<>(Arrays.asList(columns)) : new ArrayList<>();
            return this;
        }

        public Builder geometryColumn(String geometryColumn) {
            this.geometryColumn = geometryColumn;
            return this;
        }

        public Builder whereClause(String whereClause) {
            this.whereClause = whereClause;
            return this;
        }

        public Builder orderBy(String orderBy) {
            this.orderBy = orderBy;
            return this;
        }

        public Builder srid(int srid) {
            this.srid = srid;
            return this;
        }

        public Builder pageSize(int pageSize) {
            this.pageSize = pageSize;
            return this;
        }

        public Builder mappingConfig(MappingConfig mappingConfig) {
            this.mappingConfig = mappingConfig;
            return this;
        }

        public Builder dialect(SpatialSqlDialect dialect) {
            this.dialect = dialect;
            return this;
        }

        public JdbcReadOptions build() {
            return new JdbcReadOptions(this);
        }
    }
}
