package com.yonsion.easygis.storage.jdbc;

import com.yonsion.easygis.EasyGis;
import com.yonsion.easygis.annotation.GisField;
import com.yonsion.easygis.annotation.GisGeometry;
import com.yonsion.easygis.annotation.GisId;
import com.yonsion.easygis.converter.GeometryCodec;
import com.yonsion.easygis.model.GisFormat;
import com.yonsion.easygis.model.WriteResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.locationtech.jts.geom.Point;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 基于内存 H2 数据库的 JDBC 双向闭环集成测试：
 * 1. GeoJSON 导入 -> JdbcBatchStorageHandler 批量写库 & Upsert（SKIP / OVERWRITE）
 * 2. JdbcBatchSupplier 分页流式读库 -> EasyGis.write 导出为 Shapefile 并回读校验
 */
class JdbcStorageRoundTripTest {

    @TempDir
    Path tempDir;

    public static class ParcelRow {
        @GisId("id")
        @GisField("id")
        private String id;
        @GisField("name")
        private String name;
        @GisGeometry("geom")
        private Point geom;

        public ParcelRow() {
        }

        public ParcelRow(String id, String name, Point geom) {
            this.id = id;
            this.name = name;
            this.geom = geom;
        }

        public String getId() { return id; }
        public String getName() { return name; }
        public Point getGeom() { return geom; }
    }

    /**
     * 仅用于内存 H2 集成测试的 WKB 字节列方言实现，同时验证自定义 SpatialSqlDialect SPI 扩展能力。
     */
    static class H2TestSpatialDialect implements SpatialSqlDialect {
        @Override
        public String name() { return "h2-test"; }

        @Override
        public boolean supports(String databaseProductName) {
            return databaseProductName != null && databaseProductName.toLowerCase().contains("h2");
        }

        @Override
        public String geometryWriteExpression(int srid) { return "?"; }

        @Override
        public String geometryReadExpression(String geometryColumn) { return geometryColumn; }

        @Override
        public String buildUpsertSql(SpatialTableSchema schema, UpsertStrategy strategy) {
            List<String> cols = new java.util.ArrayList<>(schema.attributeColumns());
            cols.add(schema.geometryColumn());
            String placeholders = String.join(", ", java.util.Collections.nCopies(cols.size(), "?"));
            if (strategy == UpsertStrategy.OVERWRITE) {
                return "MERGE INTO " + schema.tableName() + " (" + String.join(", ", cols) + ") KEY ("
                        + String.join(", ", schema.conflictKeys()) + ") VALUES (" + placeholders + ")";
            }
            if (strategy == UpsertStrategy.SKIP) {
                return "MERGE INTO " + schema.tableName() + " t USING (VALUES (" + placeholders + ")) s("
                        + String.join(", ", cols) + ") ON t." + schema.conflictKeys().get(0) + " = s."
                        + schema.conflictKeys().get(0) + " WHEN NOT MATCHED THEN INSERT ("
                        + String.join(", ", cols) + ") VALUES (s." + String.join(", s.", cols) + ")";
            }
            return "INSERT INTO " + schema.tableName() + " (" + String.join(", ", cols) + ") VALUES (" + placeholders + ")";
        }

        @Override
        public String buildSelectPageSql(String baseSql, int offset, int limit) {
            return baseSql + " LIMIT " + limit + " OFFSET " + offset;
        }
    }

    @Test
    void shouldImportToJdbcWithUpsertAndStreamExportBackToShapefile() {
        DataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:easygis_test;DB_CLOSE_DELAY=-1", "sa", "");
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        jdbc.execute("DROP TABLE IF EXISTS t_parcel");
        jdbc.execute("CREATE TABLE t_parcel (id VARCHAR(64) PRIMARY KEY, name VARCHAR(128), geom VARBINARY(4096))");

        H2TestSpatialDialect h2Dialect = new H2TestSpatialDialect();

        // 1. 准备输入 GeoJSON
        Path inputGeoJson = tempDir.resolve("in.geojson");
        EasyGis.write(inputGeoJson, ParcelRow.class)
                .format(GisFormat.GEO_JSON)
                .doWrite(List.of(
                        new ParcelRow("1", "旧名称1", (Point) GeometryCodec.fromWkt("POINT (113.1 22.1)")),
                        new ParcelRow("2", "旧名称2", (Point) GeometryCodec.fromWkt("POINT (113.2 22.2)"))
                ));

        // 2. 通过 StorageHandler（直接作为 BatchConsumer）入库
        JdbcBatchStorageHandler<ParcelRow> insertHandler = new JdbcBatchStorageHandler<>(
                ds, ParcelRow.class,
                JdbcWriteOptions.builder("t_parcel")
                        .geometryColumn("geom")
                        .targetSrid(4326)
                        .upsertStrategy(UpsertStrategy.OVERWRITE)
                        .dialect(h2Dialect)
                        .build()
        );
        EasyGis.read(inputGeoJson, ParcelRow.class).batchSize(1).doRead(insertHandler);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM t_parcel", Integer.class)).isEqualTo(2);

        // 3. 验证 Upsert OVERWRITE 覆盖更新冲突主键（依赖 @GisId 自动识别冲突键 id）
        insertHandler.saveBatch("t_parcel", List.of(
                new ParcelRow("1", "更新后名称1", (Point) GeometryCodec.fromWkt("POINT (113.9 22.9)")),
                new ParcelRow("3", "新增记录3", (Point) GeometryCodec.fromWkt("POINT (113.3 22.3)"))
        ));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM t_parcel", Integer.class)).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT name FROM t_parcel WHERE id = '1'", String.class)).isEqualTo("更新后名称1");

        // 4. 通过 JdbcBatchSupplier 分页流式读库并直接导出为 Shapefile
        JdbcBatchSupplier<ParcelRow> supplier = new JdbcBatchSupplier<>(
                ds, ParcelRow.class,
                JdbcReadOptions.builder("t_parcel")
                        .geometryColumn("geom")
                        .orderBy("id ASC")
                        .srid(4326)
                        .pageSize(2)
                        .dialect(h2Dialect)
                        .build()
        );
        Path exportedShp = tempDir.resolve("from_db.shp");
        WriteResult wr = EasyGis.write(exportedShp, ParcelRow.class)
                .format(GisFormat.SHAPEFILE)
                .sourceSrid(4326)
                .targetSrid(4326)
                .doWrite(supplier);

        assertThat(wr.successCount()).isEqualTo(3);
        List<ParcelRow> verify = EasyGis.read(exportedShp, ParcelRow.class).doReadSync();
        assertThat(verify).extracting(ParcelRow::getName).containsExactly("更新后名称1", "旧名称2", "新增记录3");
    }
}
