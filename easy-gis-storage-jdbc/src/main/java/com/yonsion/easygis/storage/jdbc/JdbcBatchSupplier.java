package com.yonsion.easygis.storage.jdbc;

import com.yonsion.easygis.converter.FieldConverterRegistry;
import com.yonsion.easygis.converter.GeometryCodec;
import com.yonsion.easygis.engine.BatchSupplier;
import com.yonsion.easygis.mapping.GlobalMappingConfig;
import com.yonsion.easygis.mapping.MappingResolver;
import com.yonsion.easygis.mapping.RecordMapper;
import com.yonsion.easygis.mapping.ResolvedFieldMapping;
import com.yonsion.easygis.mapping.ResolvedLayerMapping;
import com.yonsion.easygis.model.CrsInfo;
import com.yonsion.easygis.model.GisRecord;
import org.locationtech.jts.geom.Geometry;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSetMetaData;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 空间表流式分页读取供给器，直接实现 {@link BatchSupplier}，
 * 可无缝传入 {@code EasyGis.write(...).doWrite(jdbcBatchSupplier)} 打通「空间库 -> SHP/GDB/GPKG/GeoJSON」一键流式导出。
 */
public class JdbcBatchSupplier<T> implements BatchSupplier<T> {

    private static final String GEOM_WKB_ALIAS = "__easygis_geom_wkb";

    private final JdbcTemplate jdbcTemplate;
    private final Class<T> targetType;
    private final JdbcReadOptions options;
    private final SpatialSqlDialect dialect;
    private final MappingResolver mappingResolver;
    private final RecordMapper recordMapper;
    private final ResolvedLayerMapping resolvedMapping;
    private final String baseSql;

    public JdbcBatchSupplier(DataSource dataSource, Class<T> targetType, JdbcReadOptions options) {
        this(dataSource, targetType, options, new SpatialSqlDialectRegistry(),
                new MappingResolver(GlobalMappingConfig.empty()), new RecordMapper(new FieldConverterRegistry()));
    }

    public JdbcBatchSupplier(DataSource dataSource,
                             Class<T> targetType,
                             JdbcReadOptions options,
                             SpatialSqlDialectRegistry dialectRegistry,
                             MappingResolver mappingResolver,
                             RecordMapper recordMapper) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
        this.targetType = targetType;
        this.options = options;
        this.dialect = options.getDialect() != null ? options.getDialect() : dialectRegistry.detect(dataSource);
        this.mappingResolver = mappingResolver;
        this.recordMapper = recordMapper;
        this.resolvedMapping = mappingResolver.resolve(options.getTableName(), targetType, options.getMappingConfig());
        this.baseSql = buildBaseSql();
    }

    @Override
    public List<T> nextBatch(int pageIndex) {
        int offset = pageIndex * options.getPageSize();
        String pagedSql = dialect.buildSelectPageSql(baseSql, offset, options.getPageSize());
        CrsInfo crs = options.getSrid() > 0 ? CrsInfo.ofSrid(options.getSrid()) : CrsInfo.unknown();

        return jdbcTemplate.query(pagedSql, (rs, rowNum) -> {
            ResultSetMetaData meta = rs.getMetaData();
            int colCount = meta.getColumnCount();
            Map<String, Object> attrs = new LinkedHashMap<>();
            Geometry geom = null;

            for (int c = 1; c <= colCount; c++) {
                String label = meta.getColumnLabel(c);
                if (GEOM_WKB_ALIAS.equalsIgnoreCase(label)
                        || (options.getGeometryColumn() != null && options.getGeometryColumn().equalsIgnoreCase(label))) {
                    byte[] wkb = rs.getBytes(c);
                    if (wkb != null && wkb.length > 0) {
                        geom = GeometryCodec.fromWkb(wkb);
                        if (options.getSrid() > 0) {
                            geom.setSRID(options.getSrid());
                        }
                    }
                } else {
                    attrs.put(label, rs.getObject(c));
                }
            }
            long globalRow = (long) offset + rowNum + 1L;
            GisRecord rec = new GisRecord(options.getTableName(), String.valueOf(globalRow), globalRow, geom, attrs, crs);
            return recordMapper.toJava(rec, resolvedMapping, StandardCharsets.UTF_8);
        });
    }

    private String buildBaseSql() {
        if (options.getCustomSql() != null && !options.getCustomSql().isBlank()) {
            return options.getCustomSql();
        }
        List<String> selectCols = new ArrayList<>();
        List<String> attrCols = !options.getAttributeColumns().isEmpty()
                ? options.getAttributeColumns()
                : resolvedMapping.attributeFields().stream().map(ResolvedFieldMapping::gisField).toList();

        if (attrCols.isEmpty()) {
            selectCols.add("*");
        } else {
            selectCols.addAll(attrCols);
        }
        if (options.getGeometryColumn() != null && !options.getGeometryColumn().isBlank()) {
            selectCols.add(dialect.geometryReadExpression(options.getGeometryColumn()) + " AS " + GEOM_WKB_ALIAS);
        }

        StringBuilder sb = new StringBuilder("SELECT ")
                .append(String.join(", ", selectCols))
                .append(" FROM ")
                .append(options.getTableName());
        if (options.getWhereClause() != null && !options.getWhereClause().isBlank()) {
            sb.append(" WHERE ").append(options.getWhereClause());
        }
        if (options.getOrderBy() != null && !options.getOrderBy().isBlank()) {
            sb.append(" ORDER BY ").append(options.getOrderBy());
        }
        return sb.toString();
    }
}
