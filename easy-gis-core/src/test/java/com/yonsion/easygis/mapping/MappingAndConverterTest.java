package com.yonsion.easygis.mapping;

import com.yonsion.easygis.EasyGis;
import com.yonsion.easygis.annotation.GisField;
import com.yonsion.easygis.annotation.GisGeometry;
import com.yonsion.easygis.annotation.GisIgnore;
import com.yonsion.easygis.converter.GeometryCodec;
import com.yonsion.easygis.engine.EasyGisEngine;
import com.yonsion.easygis.model.GeometryFormat;
import com.yonsion.easygis.model.GisFormat;
import com.yonsion.easygis.model.GisRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.locationtech.jts.geom.Point;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 四级映射优先级覆盖、MappingTemplate JSON/YAML 双向编解码、内联字典双向互转与四种几何表示自动适配测试。
 */
class MappingAndConverterTest {

    @TempDir
    Path tempDir;

    public enum Status {
        ACTIVE, INACTIVE
    }

    public static class PriorityEntity {
        // 第 2 级注解声明字段名为 ANN_NAME
        @GisField("ANN_NAME")
        private String title;

        // 第 4 级默认同名匹配（下划线转驼峰：land_code <-> landCode）
        private String landCode;

        // 双向内联字典转换（"1" <-> "农用地"，"2" <-> "建设用地"）
        @GisField(value = "DLBM", dictionary = {"1=农用地", "2=建设用地"})
        private String landType;

        // 双向日期转换
        @GisField(value = "SURVEY_DATE", format = "yyyy/MM/dd")
        private LocalDate surveyDate;

        // 枚举转换
        @GisField("STATUS")
        private Status status;

        // 忽略字段
        @GisIgnore
        private String secretNote;

        // WKT 字符串几何自动适配
        @GisGeometry(format = GeometryFormat.WKT)
        private String geomWkt;

        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }
        public String getLandCode() { return landCode; }
        public void setLandCode(String landCode) { this.landCode = landCode; }
        public String getLandType() { return landType; }
        public void setLandType(String landType) { this.landType = landType; }
        public LocalDate getSurveyDate() { return surveyDate; }
        public void setSurveyDate(LocalDate surveyDate) { this.surveyDate = surveyDate; }
        public Status getStatus() { return status; }
        public void setStatus(Status status) { this.status = status; }
        public String getSecretNote() { return secretNote; }
        public void setSecretNote(String secretNote) { this.secretNote = secretNote; }
        public String getGeomWkt() { return geomWkt; }
        public void setGeomWkt(String geomWkt) { this.geomWkt = geomWkt; }
    }

    public static class MultiGeomEntity {
        @GisGeometry(format = GeometryFormat.GEO_JSON)
        private String geomJson;

        public String getGeomJson() { return geomJson; }
        public void setGeomJson(String geomJson) { this.geomJson = geomJson; }
    }

    public static class WkbGeomEntity {
        @GisGeometry(format = GeometryFormat.WKB)
        private byte[] geomWkb;

        public byte[] getGeomWkb() { return geomWkb; }
        public void setGeomWkb(byte[] geomWkb) { this.geomWkb = geomWkb; }
    }

    @Test
    void shouldEnforceFourTierMappingPriority() {
        // 第 3 级静态全局配置：将 title -> GLOBAL_NAME，landCode -> GLOBAL_CODE
        GlobalMappingConfig global = GlobalMappingConfig.empty()
                .register("PriorityEntity", new LayerMappingConfig("L1")
                        .map("GLOBAL_NAME", "title")
                        .map("GLOBAL_CODE", "landCode"));

        MappingResolver resolver = new MappingResolver(global);

        // 不传第 1 级运行时映射时：注解（第 2 级）覆盖全局（第 3 级），无注解字段取全局配置
        ResolvedLayerMapping withoutRuntime = resolver.resolve("L1", PriorityEntity.class, null);
        assertThat(withoutRuntime.findByJavaProperty("title").orElseThrow().gisField()).isEqualTo("ANN_NAME");
        assertThat(withoutRuntime.findByJavaProperty("landCode").orElseThrow().gisField()).isEqualTo("GLOBAL_CODE");
        assertThat(withoutRuntime.findByJavaProperty("secretNote")).isEmpty();

        // 传入第 1 级运行时显式映射时：运行时映射覆盖注解与全局配置
        MappingConfig runtime = MappingConfig.create().map("UI_DRAG_NAME", "title");
        ResolvedLayerMapping withRuntime = resolver.resolve("L1", PriorityEntity.class, runtime);
        assertThat(withRuntime.findByJavaProperty("title").orElseThrow().gisField()).isEqualTo("UI_DRAG_NAME");
    }

    @Test
    void shouldRoundTripMappingTemplateJsonAndYamlAndBidirectionalDictionary() {
        MappingTemplate template = new MappingTemplate();
        template.setName("土地调查模板");
        template.setTargetSrid(4490);
        template.setFields(List.of(
                FieldMappingRule.of("CUSTOM_TITLE", "title"),
                FieldMappingRule.of("DLBM", "landType").dict("1", "农用地").dict("2", "建设用地")
        ));

        String json = MappingTemplateCodec.toJson(template);
        MappingTemplate fromJson = MappingTemplateCodec.fromJson(json);
        String yaml = MappingTemplateCodec.toYaml(fromJson);
        MappingTemplate fromYaml = MappingTemplateCodec.fromYaml(yaml);

        assertThat(fromYaml.getName()).isEqualTo("土地调查模板");
        assertThat(fromYaml.getTargetSrid()).isEqualTo(4490);
        assertThat(fromYaml.getFields()).hasSize(2);

        // 双向导出再导入验证内联字典（导出：农用地 -> "1"；导入："1" -> 农用地）、日期格式化、枚举与 WKT 几何
        Path geojson = tempDir.resolve("dict_roundtrip.geojson");
        PriorityEntity item = new PriorityEntity();
        item.setTitle("示例图斑");
        item.setLandCode("LC-009");
        item.setLandType("农用地");
        item.setSurveyDate(LocalDate.of(2026, 12, 8));
        item.setStatus(Status.ACTIVE);
        item.setSecretNote("不应导出");
        item.setGeomWkt("POINT (113.5 22.5)");

        EasyGis.write(geojson, PriorityEntity.class)
                .format(GisFormat.GEO_JSON)
                .mappingTemplate(fromYaml)
                .doWrite(List.of(item));

        // 原始 Map 读取确认 GIS 侧确实写入了编码 "1"、格式化日期与自定义字段名，且忽略了 secretNote
        List<Map<String, Object>> raw = EasyGis.readMap(geojson).doReadSync();
        assertThat(raw).hasSize(1);
        assertThat(raw.get(0)).containsEntry("CUSTOM_TITLE", "示例图斑")
                .containsEntry("DLBM", "1")
                .containsEntry("SURVEY_DATE", "2026/12/08")
                .containsEntry("STATUS", "ACTIVE")
                .doesNotContainKey("secretNote");

        // 使用同一份模板回读为 POJO，验证反向字典转换（"1" -> "农用地"）与类型还原
        List<PriorityEntity> back = EasyGis.read(geojson, PriorityEntity.class)
                .mappingTemplate(fromYaml)
                .doReadSync();
        assertThat(back).hasSize(1);
        assertThat(back.get(0).getTitle()).isEqualTo("示例图斑");
        assertThat(back.get(0).getLandType()).isEqualTo("农用地");
        assertThat(back.get(0).getSurveyDate()).isEqualTo(LocalDate.of(2026, 12, 8));
        assertThat(back.get(0).getStatus()).isEqualTo(Status.ACTIVE);
        assertThat(back.get(0).getGeomWkt()).contains("POINT");
    }

    @Test
    void shouldAdaptGeoJsonAndWkbGeometryRepresentations() {
        EasyGisEngine engine = EasyGisEngine.createDefault();
        RecordMapper mapper = engine.getRecordMapper();
        MappingResolver resolver = engine.getMappingResolver();

        Point pt = (Point) GeometryCodec.fromWkt("POINT (113.25 23.15)");
        GisRecord rec = new GisRecord("L", "1", 1L, pt, Map.of(), null);

        MultiGeomEntity jsonEntity = mapper.toJava(rec, resolver.resolve("L", MultiGeomEntity.class, null), StandardCharsets.UTF_8);
        assertThat(jsonEntity.getGeomJson()).contains("\"type\":\"Point\"").contains("113.25");

        WkbGeomEntity wkbEntity = mapper.toJava(rec, resolver.resolve("L", WkbGeomEntity.class, null), StandardCharsets.UTF_8);
        assertThat(wkbEntity.getGeomWkb()).isNotEmpty();
        GisRecord backFromWkb = mapper.toGis(wkbEntity, 1L, resolver.resolve("L", WkbGeomEntity.class, null), 4326, StandardCharsets.UTF_8);
        assertThat(backFromWkb.getGeometry().equalsTopo(pt)).isTrue();
    }
}
