package com.yonsion.easygis.crs;

import com.yonsion.easygis.EasyGis;
import com.yonsion.easygis.annotation.GisField;
import com.yonsion.easygis.annotation.GisGeometry;
import com.yonsion.easygis.converter.GeometryCodec;
import com.yonsion.easygis.exception.GisCrsException;
import com.yonsion.easygis.filter.BBoxFilter;
import com.yonsion.easygis.model.GisFormat;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.locationtech.jts.geom.Point;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 坐标系自动转换（forceXY=true、EPSG:4326/4490/3857/4547、缺 .prj 兜底 defaultSourceSrid）
 * 与 ECQL + 跨坐标系 BBoxFilter 过滤测试。
 */
class CrsAndFilterTest {

    @TempDir
    Path tempDir;

    public static class CityPoint {
        @GisField("NAME")
        private String name;
        @GisField("SCORE")
        private Double score;
        @GisGeometry
        private Point geom;

        public CityPoint() {
        }

        public CityPoint(String name, Double score, Point geom) {
            this.name = name;
            this.score = score;
            this.geom = geom;
        }

        public String getName() { return name; }
        public Double getScore() { return score; }
        public Point getGeom() { return geom; }
    }

    @Test
    void shouldTransformBetween4326And3857And4547WithLonLatOrder() {
        Path shp4326 = tempDir.resolve("cities_4326.shp");
        List<CityPoint> cities = List.of(
                new CityPoint("广州", 95.0, (Point) GeometryCodec.fromWkt("POINT (113.2644 23.1291)")),
                new CityPoint("深圳", 88.0, (Point) GeometryCodec.fromWkt("POINT (114.0579 22.5431)")),
                new CityPoint("北京", 99.0, (Point) GeometryCodec.fromWkt("POINT (116.4074 39.9042)"))
        );

        EasyGis.write(shp4326, CityPoint.class)
                .format(GisFormat.SHAPEFILE)
                .sourceSrid(4326)
                .targetSrid(4326)
                .doWrite(cities);

        // 导入时从 EPSG:4326 重投影到 Web Mercator EPSG:3857，校验经纬度轴序与精度
        List<CityPoint> in3857 = EasyGis.read(shp4326, CityPoint.class)
                .targetSrid(3857)
                .cqlFilter("SCORE >= 90")
                .doReadSync();
        assertThat(in3857).extracting(CityPoint::getName).containsExactly("广州", "北京");
        assertThat(in3857.get(0).getGeom().getX()).isCloseTo(12608535.0, Offset.offset(500.0));
        assertThat(in3857.get(0).getGeom().getY()).isCloseTo(2647626.0, Offset.offset(500.0));
        assertThat(in3857.get(0).getGeom().getSRID()).isEqualTo(3857);

        // 写出为 EPSG:4547（CGCS2000 3度带投影），再使用 EPSG:4326 的 BBoxFilter 跨坐标系过滤读取
        Path shp4547 = tempDir.resolve("cities_4547.shp");
        EasyGis.write(shp4547, CityPoint.class)
                .format(GisFormat.SHAPEFILE)
                .sourceSrid(4490)
                .targetSrid(4547)
                .doWrite(cities.subList(0, 2));

        List<CityPoint> gzOnly = EasyGis.read(shp4547, CityPoint.class)
                .bboxFilter(BBoxFilter.of(113.0, 22.9, 113.5, 23.4, 4326))
                .targetSrid(4490)
                .doReadSync();
        assertThat(gzOnly).hasSize(1);
        assertThat(gzOnly.get(0).getName()).isEqualTo("广州");
        assertThat(gzOnly.get(0).getGeom().getX()).isCloseTo(113.2644, Offset.offset(1e-3));
        assertThat(gzOnly.get(0).getGeom().getY()).isCloseTo(23.1291, Offset.offset(1e-3));
    }

    @Test
    void shouldUseDefaultSourceSridWhenPrjIsMissing() throws Exception {
        Path shp = tempDir.resolve("no_prj.shp");
        EasyGis.write(shp, CityPoint.class)
                .format(GisFormat.SHAPEFILE)
                .sourceSrid(4326)
                .targetSrid(4326)
                .doWrite(List.of(new CityPoint("测试点", 10.0, (Point) GeometryCodec.fromWkt("POINT (113.0 23.0)"))));

        // 模拟缺失 .prj 文件
        Files.deleteIfExists(tempDir.resolve("no_prj.prj"));

        // 未配置 defaultSourceSrid 且请求重投影时应抛出 GisCrsException
        assertThatThrownBy(() -> EasyGis.read(shp, CityPoint.class).targetSrid(3857).doReadSync())
                .isInstanceOf(GisCrsException.class);

        // 配置 defaultSourceSrid=4326 后成功完成兜底重投影
        List<CityPoint> projected = EasyGis.read(shp, CityPoint.class)
                .defaultSourceSrid(4326)
                .targetSrid(3857)
                .doReadSync();
        assertThat(projected).hasSize(1);
        assertThat(projected.get(0).getGeom().getSRID()).isEqualTo(3857);
    }
}
