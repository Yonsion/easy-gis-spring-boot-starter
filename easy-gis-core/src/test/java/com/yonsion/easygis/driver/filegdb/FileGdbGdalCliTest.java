package com.yonsion.easygis.driver.filegdb;

import com.yonsion.easygis.EasyGis;
import com.yonsion.easygis.annotation.GisField;
import com.yonsion.easygis.annotation.GisGeometry;
import com.yonsion.easygis.converter.GeometryCodec;
import com.yonsion.easygis.driver.DriverOptions;
import com.yonsion.easygis.engine.GisWriter;
import com.yonsion.easygis.engine.WriteLayerSpec;
import com.yonsion.easygis.filter.BBoxFilter;
import com.yonsion.easygis.model.GisDatasetMetadata;
import com.yonsion.easygis.model.GisFormat;
import com.yonsion.easygis.model.WriteResult;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.Polygon;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * FileGDB GDAL CLI 驱动测试：覆盖 ogrinfo 文本解析单元测试与本机 GDAL 3.6+ 真实多图层读写/Zip/过滤闭环测试。
 */
class FileGdbGdalCliTest {

    @TempDir
    Path tempDir;

    public static class GdbParcel {
        @GisField("BSM")
        private String bsm;
        @GisField("TBMJ")
        private Double tbmj;
        @GisGeometry
        private Polygon geom;

        public GdbParcel() {
        }

        public GdbParcel(String bsm, Double tbmj, Polygon geom) {
            this.bsm = bsm;
            this.tbmj = tbmj;
            this.geom = geom;
        }

        public String getBsm() {
            return bsm;
        }

        public Double getTbmj() {
            return tbmj;
        }

        public Polygon getGeom() {
            return geom;
        }
    }

    public static class GdbPoint {
        @GisField("MC")
        private String name;
        @GisGeometry
        private Point geom;

        public GdbPoint() {
        }

        public GdbPoint(String name, Point geom) {
            this.name = name;
            this.geom = geom;
        }

        public String getName() {
            return name;
        }

        public Point getGeom() {
            return geom;
        }
    }

    @Test
    void shouldParseOgrInfoTextSummaryAcrossGdal36AndNewer() {
        String sample = """
                INFO: Open of `demo.gdb'
                      using driver `OpenFileGDB' successful.

                Layer name: DLTB
                Geometry: Multi Polygon
                Feature Count: 128
                Extent: (113.000000, 22.500000) - (114.500000, 23.800000)
                Layer SRS WKT:
                GEOGCRS["CGCS2000",
                    DATUM["China Geodetic Coordinate System 2000",
                        ELLIPSOID["CGCS2000",6378137,298.257222101]],
                    ID["EPSG",4490]]
                Data axis to CRS axis mapping: 2,1
                FID Column = OBJECTID
                Geometry Column = SHAPE
                BSM: String (50.0) NOT NULL
                TBMJ: Real (0.0)
                YEAR_NUM: Integer (0.0)
                """;
        GisDatasetMetadata meta = OgrInfoOutputParser.parse(sample, "demo.gdb", GisFormat.FILE_GDB);
        assertThat(meta.layers()).hasSize(1);
        var layer = meta.layers().get(0);
        assertThat(layer.layerName()).isEqualTo("DLTB");
        assertThat(layer.geometryType()).isEqualTo("Multi Polygon");
        assertThat(layer.geometryColumn()).isEqualTo("SHAPE");
        assertThat(layer.featureCount()).isEqualTo(128);
        assertThat(layer.crs().srid()).isEqualTo(4490);
        assertThat(layer.extent().minX()).isEqualTo(113.0);
        assertThat(layer.fields()).hasSize(3);
        assertThat(layer.fields().get(0).name()).isEqualTo("BSM");
        assertThat(layer.fields().get(0).nullable()).isFalse();
    }

    @Test
    void shouldWriteAndReadMultiLayerFileGdbAndZipWithGdalCli() {
        Assumptions.assumeTrue(GdalCliSupport.isAvailable(DriverOptions.defaults()),
                "本机未安装 GDAL CLI，跳过真实 FileGDB 集成测试");

        Path gdbZip = tempDir.resolve("export_gdb.zip");
        List<GdbParcel> parcels = List.of(
                new GdbParcel("F01", 80.0,
                        (Polygon) GeometryCodec.fromWkt("POLYGON ((113.1 22.6, 113.2 22.6, 113.2 22.7, 113.1 22.7, 113.1 22.6))")),
                new GdbParcel("F02", 260.5,
                        (Polygon) GeometryCodec.fromWkt("POLYGON ((114.0 23.0, 114.2 23.0, 114.2 23.2, 114.0 23.2, 114.0 23.0))"))
        );
        List<GdbPoint> points = List.of(
                new GdbPoint("控制点甲", (Point) GeometryCodec.fromWkt("POINT (113.15 22.65)"))
        );

        WriteResult wr;
        try (GisWriter writer = EasyGis.write(gdbZip).format(GisFormat.FILE_GDB).build()) {
            writer.write(WriteLayerSpec.of("DLTB", GdbParcel.class).targetSrid(4490), parcels);
            writer.write(WriteLayerSpec.of("KZD", GdbPoint.class).targetSrid(4490), points);
            wr = writer.finish();
        }
        assertThat(wr.successCount()).isEqualTo(3);

        GisDatasetMetadata meta = EasyGis.metadata(gdbZip).preview();
        assertThat(meta.format()).isEqualTo(GisFormat.FILE_GDB);
        assertThat(meta.layers()).extracting("layerName").containsExactlyInAnyOrder("DLTB", "KZD");

        // 结合 ECQL 与 BBox 空间过滤读取 FileGDB 图层
        List<GdbParcel> filtered = EasyGis.read(gdbZip, GdbParcel.class)
                .layer("DLTB")
                .cqlFilter("TBMJ > 100")
                .bboxFilter(BBoxFilter.of(113.9, 22.9, 114.3, 23.3, 4490))
                .doReadSync();
        assertThat(filtered).hasSize(1);
        assertThat(filtered.get(0).getBsm()).isEqualTo("F02");
        assertThat(filtered.get(0).getTbmj()).isEqualTo(260.5);
    }
}
