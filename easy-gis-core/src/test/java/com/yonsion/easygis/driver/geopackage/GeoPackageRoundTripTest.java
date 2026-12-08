package com.yonsion.easygis.driver.geopackage;

import com.yonsion.easygis.EasyGis;
import com.yonsion.easygis.annotation.GisField;
import com.yonsion.easygis.annotation.GisGeometry;
import com.yonsion.easygis.converter.GeometryCodec;
import com.yonsion.easygis.engine.GisWriter;
import com.yonsion.easygis.engine.LayerReadSpec;
import com.yonsion.easygis.engine.WriteLayerSpec;
import com.yonsion.easygis.model.GisDatasetMetadata;
import com.yonsion.easygis.model.GisFormat;
import com.yonsion.easygis.model.ReadResult;
import com.yonsion.easygis.model.WriteResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.Polygon;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GeoPackage 单文件多图层写出、元数据预览与按图层独立 LayerReadSpec 分批读取闭环测试。
 */
class GeoPackageRoundTripTest {

    @TempDir
    Path tempDir;

    public static class Parcel {
        @GisField("code")
        private String code;
        @GisField("area")
        private Double area;
        @GisGeometry("geom")
        private Polygon geom;

        public Parcel() {
        }

        public Parcel(String code, Double area, Polygon geom) {
            this.code = code;
            this.area = area;
            this.geom = geom;
        }

        public String getCode() {
            return code;
        }

        public Double getArea() {
            return area;
        }

        public Polygon getGeom() {
            return geom;
        }
    }

    public static class Poi {
        @GisField("title")
        private String title;
        @GisGeometry("geom")
        private Point geom;

        public Poi() {
        }

        public Poi(String title, Point geom) {
            this.title = title;
            this.geom = geom;
        }

        public String getTitle() {
            return title;
        }

        public Point getGeom() {
            return geom;
        }
    }

    @Test
    void shouldWriteAndReadMultipleLayersInSingleGeoPackage() {
        Path gpkg = tempDir.resolve("multi_layers.gpkg");
        List<Parcel> parcels = List.of(
                new Parcel("G01", 100.5, (Polygon) GeometryCodec.fromWkt("POLYGON ((113 22, 113.1 22, 113.1 22.1, 113 22.1, 113 22))")),
                new Parcel("G02", 200.5, (Polygon) GeometryCodec.fromWkt("POLYGON ((113.2 22, 113.3 22, 113.3 22.1, 113.2 22.1, 113.2 22))")),
                new Parcel("G03", 300.5, (Polygon) GeometryCodec.fromWkt("POLYGON ((113.4 22, 113.5 22, 113.5 22.1, 113.4 22.1, 113.4 22))"))
        );
        List<Poi> pois = List.of(
                new Poi("政务大厅", (Point) GeometryCodec.fromWkt("POINT (113.05 22.05)")),
                new Poi("自然资源局", (Point) GeometryCodec.fromWkt("POINT (113.25 22.05)"))
        );

        WriteResult wr;
        try (GisWriter writer = EasyGis.write(gpkg).format(GisFormat.GEO_PACKAGE).build()) {
            writer.write(WriteLayerSpec.of("parcels", Parcel.class).targetSrid(4326), parcels);
            writer.write(WriteLayerSpec.of("pois", Poi.class).targetSrid(4326), pois);
            wr = writer.finish();
        }
        assertThat(wr.successCount()).isEqualTo(5);

        GisDatasetMetadata meta = EasyGis.metadata(gpkg).preview();
        assertThat(meta.format()).isEqualTo(GisFormat.GEO_PACKAGE);
        assertThat(meta.layers()).extracting("layerName").containsExactlyInAnyOrder("parcels", "pois");

        // 按图层独立配置不同目标 POJO、不同 batchSize 与不同消费者
        List<Parcel> readParcels = new ArrayList<>();
        List<Integer> parcelBatchSizes = new ArrayList<>();
        List<Poi> readPois = new ArrayList<>();

        ReadResult rr = EasyGis.read(gpkg, Object.class)
                .addLayer(LayerReadSpec.of("parcels", Parcel.class)
                        .batchSize(2)
                        .consumer(batch -> {
                            parcelBatchSizes.add(batch.size());
                            readParcels.addAll(batch.records());
                        }))
                .addLayer(LayerReadSpec.of("pois", Poi.class)
                        .batchSize(10)
                        .consumer(batch -> readPois.addAll(batch.records())))
                .doRead();

        assertThat(rr.successCount()).isEqualTo(5);
        assertThat(parcelBatchSizes).containsExactly(2, 1);
        assertThat(readParcels).extracting(Parcel::getCode).containsExactly("G01", "G02", "G03");
        assertThat(readPois).extracting(Poi::getTitle).containsExactly("政务大厅", "自然资源局");
    }
}
