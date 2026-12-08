package com.yonsion.easygis.storage.jdbc;

import com.yonsion.easygis.converter.FieldConverterRegistry;
import com.yonsion.easygis.converter.GeometryCodec;
import com.yonsion.easygis.mapping.GlobalMappingConfig;
import com.yonsion.easygis.mapping.MappingResolver;
import com.yonsion.easygis.mapping.RecordMapper;
import com.yonsion.easygis.mapping.ResolvedFieldMapping;
import com.yonsion.easygis.mapping.ResolvedLayerMapping;
import com.yonsion.easygis.model.GisRecord;
import org.locationtech.jts.geom.Geometry;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

/**
 * 基于 Spring {@link JdbcTemplate} 与 {@link SpatialSqlDialect} 的空间批量写入/Upsert 处理器。
 * 直接实现 {@link StorageHandler}，支持 {@code @GisId} 自动识别冲突键与 {@code SKIP/OVERWRITE/ERROR} 策略。
 */
public class JdbcBatchStorageHandler<T> implements StorageHandler<T> {

    private final JdbcTemplate jdbcTemplate;
    private final Class<T> entityType;
    private final JdbcWriteOptions options;
    private final SpatialSqlDialect dialect;
    private final MappingResolver mappingResolver;
    private final RecordMapper recordMapper;

    public JdbcBatchStorageHandler(DataSource dataSource,
                                   Class<T> entityType,
                                   JdbcWriteOptions options) {
        this(dataSource, entityType, options, new SpatialSqlDialectRegistry(),
                new MappingResolver(GlobalMappingConfig.empty()), new RecordMapper(new FieldConverterRegistry()));
    }

    public JdbcBatchStorageHandler(DataSource dataSource,
                                   Class<T> entityType,
                                   JdbcWriteOptions options,
                                   SpatialSqlDialectRegistry dialectRegistry,
                                   MappingResolver mappingResolver,
                                   RecordMapper recordMapper) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
        this.entityType = entityType;
        this.options = options;
        this.dialect = options.getDialect() != null ? options.getDialect() : dialectRegistry.detect(dataSource);
        this.mappingResolver = mappingResolver;
        this.recordMapper = recordMapper;
    }

    @Override
    public void saveBatch(String layerName, List<T> records) {
        if (records == null || records.isEmpty()) {
            return;
        }
        ResolvedLayerMapping mapping = mappingResolver.resolve(layerName, entityType, options.getMappingConfig());

        List<GisRecord> gisRecords = new ArrayList<>(records.size());
        for (int i = 0; i < records.size(); i++) {
            gisRecords.add(recordMapper.toGis(records.get(i), i + 1L, mapping,
                    options.getTargetSrid() > 0 ? options.getTargetSrid() : null, StandardCharsets.UTF_8));
        }

        List<String> attrCols = resolveAttributeColumns(mapping, gisRecords.get(0));
        String geomCol = (options.getGeometryColumn() != null && !options.getGeometryColumn().isBlank())
                ? options.getGeometryColumn() : mapping.geometryColumn();
        boolean hasGeom = geomCol != null && !geomCol.isBlank()
                && (mapping.geometryField() != null || gisRecords.stream().anyMatch(r -> r.getGeometry() != null));

        List<String> conflictKeys = !options.getConflictKeys().isEmpty()
                ? options.getConflictKeys()
                : mapping.idFields().stream().map(ResolvedFieldMapping::gisField).toList();

        SpatialTableSchema schema = new SpatialTableSchema(
                options.getTableName(),
                hasGeom ? geomCol : null,
                options.getTargetSrid(),
                attrCols,
                conflictKeys
        );
        String sql = dialect.buildUpsertSql(schema, options.getUpsertStrategy());

        jdbcTemplate.batchUpdate(sql, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(PreparedStatement ps, int i) throws SQLException {
                GisRecord rec = gisRecords.get(i);
                int paramIdx = 1;
                for (String col : attrCols) {
                    Object val = rec.getAttributes().get(col);
                    ps.setObject(paramIdx++, val);
                }
                if (hasGeom) {
                    Geometry geom = rec.getGeometry();
                    if (geom == null) {
                        ps.setNull(paramIdx, Types.BINARY);
                    } else {
                        ps.setBytes(paramIdx, GeometryCodec.toWkb(geom));
                    }
                }
            }

            @Override
            public int getBatchSize() {
                return gisRecords.size();
            }
        });
    }

    private List<String> resolveAttributeColumns(ResolvedLayerMapping mapping, GisRecord sample) {
        if (!mapping.attributeFields().isEmpty()) {
            return mapping.attributeFields().stream().map(ResolvedFieldMapping::gisField).toList();
        }
        return new ArrayList<>(sample.getAttributes().keySet());
    }
}
