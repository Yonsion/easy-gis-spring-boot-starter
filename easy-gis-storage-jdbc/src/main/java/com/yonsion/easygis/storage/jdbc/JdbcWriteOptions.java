package com.yonsion.easygis.storage.jdbc;

import com.yonsion.easygis.mapping.MappingConfig;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * {@link JdbcBatchStorageHandler} 批量写库配置参数。
 */
public final class JdbcWriteOptions {

    private final String tableName;
    private final String geometryColumn;
    private final int targetSrid;
    private final List<String> conflictKeys;
    private final UpsertStrategy upsertStrategy;
    private final MappingConfig mappingConfig;
    private final SpatialSqlDialect dialect;

    private JdbcWriteOptions(Builder builder) {
        this.tableName = builder.tableName;
        this.geometryColumn = builder.geometryColumn;
        this.targetSrid = builder.targetSrid;
        this.conflictKeys = List.copyOf(builder.conflictKeys);
        this.upsertStrategy = builder.upsertStrategy != null ? builder.upsertStrategy : UpsertStrategy.ERROR;
        this.mappingConfig = builder.mappingConfig;
        this.dialect = builder.dialect;
    }

    public static Builder builder(String tableName) {
        return new Builder(tableName);
    }

    public String getTableName() {
        return tableName;
    }

    public String getGeometryColumn() {
        return geometryColumn;
    }

    public int getTargetSrid() {
        return targetSrid;
    }

    public List<String> getConflictKeys() {
        return conflictKeys;
    }

    public UpsertStrategy getUpsertStrategy() {
        return upsertStrategy;
    }

    public MappingConfig getMappingConfig() {
        return mappingConfig;
    }

    public SpatialSqlDialect getDialect() {
        return dialect;
    }

    public static final class Builder {
        private final String tableName;
        private String geometryColumn;
        private int targetSrid = 0;
        private List<String> conflictKeys = new ArrayList<>();
        private UpsertStrategy upsertStrategy = UpsertStrategy.ERROR;
        private MappingConfig mappingConfig;
        private SpatialSqlDialect dialect;

        public Builder(String tableName) {
            this.tableName = tableName;
        }

        public Builder geometryColumn(String geometryColumn) {
            this.geometryColumn = geometryColumn;
            return this;
        }

        public Builder targetSrid(int targetSrid) {
            this.targetSrid = targetSrid;
            return this;
        }

        public Builder conflictKeys(String... keys) {
            this.conflictKeys = keys != null ? new ArrayList<>(Arrays.asList(keys)) : new ArrayList<>();
            return this;
        }

        public Builder upsertStrategy(UpsertStrategy strategy) {
            this.upsertStrategy = strategy;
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

        public JdbcWriteOptions build() {
            return new JdbcWriteOptions(this);
        }
    }
}
