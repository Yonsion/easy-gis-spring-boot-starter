package com.yonsion.easygis.driver.shapefile;

import com.yonsion.easygis.EasyGis;
import com.yonsion.easygis.annotation.GisField;
import com.yonsion.easygis.annotation.GisGeometry;
import com.yonsion.easygis.annotation.GisTable;
import com.yonsion.easygis.converter.GeometryCodec;
import com.yonsion.easygis.engine.GisWriter;
import com.yonsion.easygis.engine.WriteLayerSpec;
import com.yonsion.easygis.io.GisInputSources;
import com.yonsion.easygis.model.GisDatasetMetadata;
import com.yonsion.easygis.model.GisFormat;
import com.yonsion.easygis.model.WriteResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.Point;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Shapefile 双向读写闭环测试：POJO/Map、GBK/UTF-8 中文编码、字段截断对照表、多图层打包 Zip 与元数据预览。
 */
class ShapefileRoundTripTest {

    @TempDir
    Path tempDir;

    @GisTable(layer = "DLTB", srid = 4326)
    public static class LandParcel {
        @GisField("parcel_code_long")
        private String code;

        @GisField("DKMC")
        private String name;

        @GisField("TBMJ")
        private Double area;

        @GisGeometry("the_geom")
        private Geometry geometry;

        public LandParcel() {
        }

        public LandParcel(String code, String name, Double area, Geometry geometry) {
            this.code = code;
            this.name = name;
            this.area = area;
            this.geometry = geometry;
        }

        public String getCode() {
            return code;
        }

        public String getName() {
            return name;
        }

        public Double getArea() {
            return area;
        }

        public Geometry getGeometry() {
            return geometry;
        }
    }

    public static class SitePoint {
        @GisField("SITE_NAME")
        private String siteName;

        @GisGeometry
        private Point location;

        public SitePoint() {
        }

        public SitePoint(String siteName, Point location) {
            this.siteName = siteName;
            this.location = location;
        }

        public String getSiteName() {
            return siteName;
        }

        public Point getLocation() {
            return location;
        }
    }

    @Test
    void shouldWriteAndReadSingleShapefileWithGbkChineseAndFieldMapping() {
        Charset gbk = Charset.forName("GBK");
        Path shpFile = tempDir.resolve("parcels.shp");
        List<LandParcel> input = List.of(
                new LandParcel("P001", "一号农田地块", 123.45,
                        GeometryCodec.fromWkt("POLYGON ((113.1 22.5, 113.2 22.5, 113.2 22.6, 113.1 22.6, 113.1 22.5))")),
                new LandParcel("P002", "二号林地地块", 456.78,
                        GeometryCodec.fromWkt("POLYGON ((113.3 22.7, 113.4 22.7, 113.4 22.8, 113.3 22.8, 113.3 22.7))"))
        );

        WriteResult writeResult = EasyGis.write(shpFile, LandParcel.class)
                .format(GisFormat.SHAPEFILE)
                .layer("DLTB")
                .sourceSrid(4326)
                .targetSrid(4326)
                .charset(gbk)
                .doWrite(input);

        assertThat(writeResult.successCount()).isEqualTo(2);
        assertThat(writeResult.fieldNameMapping().get("DLTB"))
                .containsEntry("parcel_code_long", "parcel_cod");

        // 元数据预览校验（自动识别 .cpg GBK 与 .prj 4326）
        GisDatasetMetadata meta = EasyGis.metadata(shpFile).preview();
        assertThat(meta.format()).isEqualTo(GisFormat.SHAPEFILE);
        assertThat(meta.layers()).hasSize(1);
        assertThat(meta.layers().get(0).featureCount()).isEqualTo(2);
        assertThat(meta.layers().get(0).extent()).isNotNull();

        // Map 模式回读验证中文属性与字段值
        List<Map<String, Object>> maps = EasyGis.readMap(shpFile).doReadSync();
        assertThat(maps).hasSize(2);
        assertThat(maps.get(0).get("DKMC")).isEqualTo("一号农田地块");
        assertThat(maps.get(1).get("DKMC")).isEqualTo("二号林地地块");
        assertThat(maps.get(0).get("parcel_cod")).isEqualTo("P001");
    }

    @Test
    void shouldWriteMultipleShapefileLayersIntoSingleOutputStreamZipAndReadBack() {
        ByteArrayOutputStream zipOut = new ByteArrayOutputStream();
        List<LandParcel> parcels = List.of(
                new LandParcel("A1", "耕地A", 88.5,
                        GeometryCodec.fromWkt("POLYGON ((114.0 23.0, 114.1 23.0, 114.1 23.1, 114.0 23.1, 114.0 23.0))"))
        );
        List<SitePoint> points = List.of(
                new SitePoint("监测点1", (Point) GeometryCodec.fromWkt("POINT (114.05 23.05)")),
                new SitePoint("监测点2", (Point) GeometryCodec.fromWkt("POINT (114.08 23.08)"))
        );

        WriteResult result;
        try (GisWriter writer = EasyGis.write(zipOut)
                .format(GisFormat.SHAPEFILE)
                .charset(StandardCharsets.UTF_8)
                .build()) {
            writer.write(WriteLayerSpec.of("DLTB", LandParcel.class).targetSrid(4326), parcels);
            writer.write(WriteLayerSpec.of("SITES", SitePoint.class).targetSrid(4326), points);
            result = writer.finish();
        }

        assertThat(result.successCount()).isEqualTo(3);
        assertThat(result.layerSuccessCounts()).containsEntry("DLTB", 1L).containsEntry("SITES", 2L);

        byte[] zipBytes = zipOut.toByteArray();
        GisDatasetMetadata meta = EasyGis.metadata(GisInputSources.fromBytes(zipBytes, "multi.zip")).preview();
        assertThat(meta.format()).isEqualTo(GisFormat.SHAPEFILE);
        assertThat(meta.layers()).extracting("layerName").containsExactlyInAnyOrder("DLTB", "SITES");

        List<SitePoint> readPoints = EasyGis.read(GisInputSources.fromBytes(zipBytes, "multi.zip"), SitePoint.class)
                .layer("SITES")
                .doReadSync();
        assertThat(readPoints).hasSize(2);
        assertThat(readPoints.get(0).getSiteName()).isEqualTo("监测点1");
        assertThat(readPoints.get(0).getLocation().getX()).isCloseTo(114.05, org.assertj.core.data.Offset.offset(1e-6));
    }
}
