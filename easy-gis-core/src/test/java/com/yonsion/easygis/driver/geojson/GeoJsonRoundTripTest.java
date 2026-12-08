package com.yonsion.easygis.driver.geojson;

import com.yonsion.easygis.EasyGis;
import com.yonsion.easygis.annotation.GisField;
import com.yonsion.easygis.annotation.GisGeometry;
import com.yonsion.easygis.converter.GeometryCodec;
import com.yonsion.easygis.model.GisDatasetMetadata;
import com.yonsion.easygis.model.GisFormat;
import com.yonsion.easygis.model.WriteResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.locationtech.jts.geom.Geometry;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GeoJSON 流式分批导出（BatchSupplier）与流式导入全几何类型闭环测试。
 */
class GeoJsonRoundTripTest {

    @TempDir
    Path tempDir;

    public static class FeatureDto {
        @GisField("id")
        private Integer id;
        @GisField("label")
        private String label;
        @GisGeometry
        private Geometry geometry;

        public FeatureDto() {
        }

        public FeatureDto(Integer id, String label, Geometry geometry) {
            this.id = id;
            this.label = label;
            this.geometry = geometry;
        }

        public Integer getId() {
            return id;
        }

        public String getLabel() {
            return label;
        }

        public Geometry getGeometry() {
            return geometry;
        }
    }

    @Test
    void shouldStreamWriteViaBatchSupplierAndReadAllGeometryTypes() {
        Path outFile = tempDir.resolve("mixed.geojson");
        List<List<FeatureDto>> pages = List.of(
                List.of(
                        new FeatureDto(1, "点", GeometryCodec.fromWkt("POINT (116.4 39.9)")),
                        new FeatureDto(2, "线", GeometryCodec.fromWkt("LINESTRING (116.1 39.1, 116.5 39.5)"))
                ),
                List.of(
                        new FeatureDto(3, "面", GeometryCodec.fromWkt("POLYGON ((116 39, 117 39, 117 40, 116 40, 116 39))")),
                        new FeatureDto(4, "多面", GeometryCodec.fromWkt(
                                "MULTIPOLYGON (((110 20, 111 20, 111 21, 110 21, 110 20)), ((112 22, 113 22, 113 23, 112 23, 112 22)))"))
                )
        );

        WriteResult wr = EasyGis.write(outFile, FeatureDto.class)
                .format(GisFormat.GEO_JSON)
                .layer("mixed")
                .targetSrid(4326)
                .doWrite(pageIndex -> pageIndex < pages.size() ? pages.get(pageIndex) : List.of());

        assertThat(wr.successCount()).isEqualTo(4);

        GisDatasetMetadata meta = EasyGis.metadata(outFile).preview();
        assertThat(meta.format()).isEqualTo(GisFormat.GEO_JSON);
        assertThat(meta.layers().get(0).featureCount()).isEqualTo(4);

        List<FeatureDto> imported = new ArrayList<>();
        EasyGis.read(outFile, FeatureDto.class)
                .batchSize(2)
                .doRead(batch -> imported.addAll(batch.records()));

        assertThat(imported).hasSize(4);
        assertThat(imported.get(0).getGeometry().getGeometryType()).isEqualTo("Point");
        assertThat(imported.get(1).getGeometry().getGeometryType()).isEqualTo("LineString");
        assertThat(imported.get(2).getGeometry().getGeometryType()).isEqualTo("Polygon");
        assertThat(imported.get(3).getGeometry().getGeometryType()).isEqualTo("MultiPolygon");
    }
}
