package com.yonsion.easygis.driver.mdb;

import com.healthmarketscience.jackcess.ColumnBuilder;
import com.healthmarketscience.jackcess.DataType;
import com.healthmarketscience.jackcess.Database;
import com.healthmarketscience.jackcess.DatabaseBuilder;
import com.healthmarketscience.jackcess.Table;
import com.healthmarketscience.jackcess.TableBuilder;
import com.yonsion.easygis.EasyGis;
import com.yonsion.easygis.annotation.GisField;
import com.yonsion.easygis.annotation.GisGeometry;
import com.yonsion.easygis.converter.GeometryCodec;
import com.yonsion.easygis.engine.GisWriter;
import com.yonsion.easygis.engine.WriteLayerSpec;
import com.yonsion.easygis.model.GisDatasetMetadata;
import com.yonsion.easygis.model.GisFieldSchema;
import com.yonsion.easygis.model.GisFormat;
import com.yonsion.easygis.model.GisLayerMetadata;
import com.yonsion.easygis.model.WriteResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.locationtech.jts.geom.Geometry;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Personal GDB (.mdb) 纯 Java Jackcess 读写闭环与 ESRI Shape BLOB 二进制编解码测试。
 */
class MdbRoundTripTest {

    @TempDir
    Path tempDir;

    public static class MdbFeature {
        @GisField("BSM")
        private String bsm;
        @GisField("TBMJ")
        private Double area;
        @GisGeometry("Shape")
        private Geometry geometry;

        public MdbFeature() {
        }

        public MdbFeature(String bsm, Double area, Geometry geometry) {
            this.bsm = bsm;
            this.area = area;
            this.geometry = geometry;
        }

        public String getBsm() {
            return bsm;
        }

        public Double getArea() {
            return area;
        }

        public Geometry getGeometry() {
            return geometry;
        }
    }

    @Test
    void shouldEncodeAndDecodeEsriShapeBlobsForAllGeometryTypes() {
        List<String> wkts = List.of(
                "POINT (113.2644 23.1291)",
                "LINESTRING (113.0 23.0, 113.5 23.5, 114.0 23.2)",
                // 带内洞的 Polygon，验证外环顺时针与内洞逆时针编码还原
                "POLYGON ((0 0, 10 0, 10 10, 0 10, 0 0), (2 2, 2 8, 8 8, 8 2, 2 2))",
                "MULTIPOLYGON (((0 0, 4 0, 4 4, 0 4, 0 0)), ((6 6, 9 6, 9 9, 6 9, 6 6)))"
        );
        for (String wkt : wkts) {
            Geometry original = GeometryCodec.fromWkt(wkt);
            byte[] blob = EsriShapeBlobCodec.encode(original);
            Geometry decoded = EsriShapeBlobCodec.decode(blob);
            assertThat(decoded).isNotNull();
            assertThat(decoded.equalsTopo(original)).isTrue();
        }
    }

    @Test
    void shouldWriteAndReadMultiLayerMdbViaPureJavaJackcess() {
        Path mdbPath = tempDir.resolve("personal_gdb.mdb");
        List<MdbFeature> layer1 = List.of(
                new MdbFeature("MDB_01", 321.5,
                        GeometryCodec.fromWkt("POLYGON ((113.1 22.1, 113.3 22.1, 113.3 22.3, 113.1 22.3, 113.1 22.1))")),
                new MdbFeature("MDB_02", 654.25,
                        GeometryCodec.fromWkt("POLYGON ((113.4 22.4, 113.6 22.4, 113.6 22.6, 113.4 22.6, 113.4 22.4))"))
        );
        List<MdbFeature> layer2 = List.of(
                new MdbFeature("PT_01", 0.0, GeometryCodec.fromWkt("POINT (113.2 22.2)"))
        );

        WriteResult wr;
        try (GisWriter writer = EasyGis.write(mdbPath).format(GisFormat.PERSONAL_GDB).build()) {
            writer.write(WriteLayerSpec.of("DLTB", MdbFeature.class).targetSrid(4326), layer1);
            writer.write(WriteLayerSpec.of("KZD", MdbFeature.class).targetSrid(4326), layer2);
            wr = writer.finish();
        }
        assertThat(wr.successCount()).isEqualTo(3);

        GisDatasetMetadata meta = EasyGis.metadata(mdbPath).preview();
        assertThat(meta.format()).isEqualTo(GisFormat.PERSONAL_GDB);
        assertThat(meta.layers()).extracting("layerName").containsExactlyInAnyOrder("DLTB", "KZD");
        assertThat(meta.findLayer("DLTB").orElseThrow().crs().srid()).isEqualTo(4326);

        List<MdbFeature> readBack = EasyGis.read(mdbPath, MdbFeature.class).layer("DLTB").doReadSync();
        assertThat(readBack).hasSize(2);
        assertThat(readBack.get(0).getBsm()).isEqualTo("MDB_01");
        assertThat(readBack.get(0).getArea()).isEqualTo(321.5);
        assertThat(readBack.get(0).getGeometry().equalsTopo(layer1.get(0).getGeometry())).isTrue();
    }

    @Test
    void shouldIgnoreArcGisSystemTablesRegisteredInGdbGeomColumns() throws Exception {
        Path mdbPath = tempDir.resolve("arcgis10_with_gdb_items.mdb");
        Geometry polygon = GeometryCodec.fromWkt("POLYGON ((106.22 23.02, 106.23 23.02, 106.23 23.03, 106.22 23.03, 106.22 23.02))");
        byte[] shapeBlob = EsriShapeBlobCodec.encode(polygon);

        try (Database db = DatabaseBuilder.create(Database.FileFormat.V2000, mdbPath.toFile())) {
            Table srs = new TableBuilder("GDB_SpatialRefs")
                    .addColumn(new ColumnBuilder("SRID", DataType.LONG))
                    .addColumn(new ColumnBuilder("SRTEXT", DataType.MEMO))
                    .addColumn(new ColumnBuilder("AUTH_SRID", DataType.LONG))
                    .toTable(db);
            srs.addRow(1, "GEOGCS[\"GCS_WGS_1984\",DATUM[\"D_WGS_1984\",SPHEROID[\"WGS_1984\",6378137.0,298.257223563]],PRIMEM[\"Greenwich\",0.0],UNIT[\"Degree\",0.0174532925199433]]", 4326);

            Table gdbItems = new TableBuilder("GDB_Items")
                    .addColumn(new ColumnBuilder("ObjectID", DataType.LONG))
                    .addColumn(new ColumnBuilder("Name", DataType.TEXT).setLengthInUnits(160))
                    .addColumn(new ColumnBuilder("Shape", DataType.OLE))
                    .toTable(db);
            gdbItems.addRow(1, "Workspace", null);
            gdbItems.addRow(2, "DLTB", shapeBlob);

            Table dltb = new TableBuilder("DLTB")
                    .addColumn(new ColumnBuilder("OBJECTID", DataType.LONG))
                    .addColumn(new ColumnBuilder("Shape", DataType.OLE))
                    .addColumn(new ColumnBuilder("BSM", DataType.TEXT).setLengthInUnits(18))
                    .addColumn(new ColumnBuilder("TBMJ", DataType.DOUBLE))
                    .toTable(db);
            dltb.addRow(1, shapeBlob, "450108LCN11031", 21.68);

            // 模拟 ArcGIS 10.x：GDB_Items 排在用户业务表 DLTB 之前
            Table geomCols = new TableBuilder("GDB_GeomColumns")
                    .addColumn(new ColumnBuilder("TableName", DataType.TEXT))
                    .addColumn(new ColumnBuilder("FieldName", DataType.TEXT))
                    .addColumn(new ColumnBuilder("ShapeType", DataType.LONG))
                    .addColumn(new ColumnBuilder("ExtentLeft", DataType.DOUBLE))
                    .addColumn(new ColumnBuilder("ExtentBottom", DataType.DOUBLE))
                    .addColumn(new ColumnBuilder("ExtentRight", DataType.DOUBLE))
                    .addColumn(new ColumnBuilder("ExtentTop", DataType.DOUBLE))
                    .addColumn(new ColumnBuilder("SRID", DataType.LONG))
                    .toTable(db);
            geomCols.addRow("GDB_Items", "Shape", 4, 106.22, 23.02, 106.23, 23.03, 1);
            geomCols.addRow("DLTB", "Shape", 4, 106.22, 23.02, 106.23, 23.03, 1);
        }

        GisDatasetMetadata meta = EasyGis.metadata(mdbPath).preview();
        assertThat(meta.layers()).extracting(GisLayerMetadata::layerName).containsExactly("DLTB");

        // 未显式指定图层名时，应默认读取业务图层 DLTB 而非 GDB_Items
        List<MdbFeature> defaultRead = EasyGis.read(mdbPath, MdbFeature.class).doReadSync();
        assertThat(defaultRead).hasSize(1);
        assertThat(defaultRead.get(0).getBsm()).isEqualTo("450108LCN11031");
        assertThat(defaultRead.get(0).getArea()).isEqualTo(21.68);
    }

    @Test
    void shouldReportTextFieldLengthInCharactersRatherThanUtf16Bytes() throws Exception {
        Path mdbPath = tempDir.resolve("text_length_units.mdb");
        byte[] shapeBlob = EsriShapeBlobCodec.encode(GeometryCodec.fromWkt("POINT (106.22 23.02)"));

        try (Database db = DatabaseBuilder.create(Database.FileFormat.V2000, mdbPath.toFile())) {
            Table dltb = new TableBuilder("DLTB")
                    .addColumn(new ColumnBuilder("OBJECTID", DataType.LONG))
                    .addColumn(new ColumnBuilder("Shape", DataType.OLE))
                    .addColumn(new ColumnBuilder("BSM", DataType.TEXT).setLengthInUnits(18))
                    .addColumn(new ColumnBuilder("ZLDWMC", DataType.TEXT).setLengthInUnits(255))
                    .toTable(db);
            dltb.addRow(1, shapeBlob, "450108LCN11031", "测试单位");

            Table geomCols = new TableBuilder("GDB_GeomColumns")
                    .addColumn(new ColumnBuilder("TableName", DataType.TEXT))
                    .addColumn(new ColumnBuilder("FieldName", DataType.TEXT))
                    .addColumn(new ColumnBuilder("ShapeType", DataType.LONG))
                    .addColumn(new ColumnBuilder("SRID", DataType.LONG))
                    .toTable(db);
            geomCols.addRow("DLTB", "Shape", 1, null);
        }

        GisLayerMetadata layer = EasyGis.metadata(mdbPath).preview().findLayer("DLTB").orElseThrow();
        GisFieldSchema bsm = layer.fields().stream().filter(f -> "BSM".equals(f.name())).findFirst().orElseThrow();
        GisFieldSchema zldwmc = layer.fields().stream().filter(f -> "ZLDWMC".equals(f.name())).findFirst().orElseThrow();
        assertThat(bsm.length()).isEqualTo(18);
        assertThat(zldwmc.length()).isEqualTo(255);
    }
}
