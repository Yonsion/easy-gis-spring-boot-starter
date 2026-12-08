package com.yonsion.easygis.demo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yonsion.easygis.demo.dto.DynamicExportRequest;
import com.yonsion.easygis.demo.model.LandParcel;
import com.yonsion.easygis.demo.repository.InMemoryGisRepository;
import com.yonsion.easygis.mapping.FieldMappingRule;
import com.yonsion.easygis.mapping.MappingTemplate;
import com.yonsion.easygis.mapping.MappingTemplateCodec;
import com.yonsion.easygis.model.GisFormat;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * EasyGIS Demo 端到端 MockMvc 集成测试，验证全部接口、五种 GIS 格式往返、
 * 过滤与重投影、动态模板与静态映射、多图层导出、格式转换、全局异常处理及 OpenAPI 文档。
 */
@SpringBootTest
@AutoConfigureMockMvc
class GisDemoControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private InMemoryGisRepository repository;

    @BeforeEach
    void resetSeedData() {
        repository.reset();
    }

    @Test
    void shouldListSeedDataAndSerializeJtsGeometryAsGeoJson() throws Exception {
        mockMvc.perform(get("/api/gis/parcels"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.length()").value(4))
                .andExpect(jsonPath("$.data[0].id").value("DLTB-001"))
                .andExpect(jsonPath("$.data[0].geometry.type").value("Polygon"))
                .andExpect(jsonPath("$.data[0].geometry.coordinates").isArray());

        mockMvc.perform(get("/api/gis/points"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[0].geometryWkt").value("POINT (113.3250 23.1250)"));

        mockMvc.perform(post("/api/gis/reset"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.parcels").value(4))
                .andExpect(jsonPath("$.data.points").value(3));
    }

    @ParameterizedTest
    @EnumSource(value = GisFormat.class, names = {"GEO_JSON", "SHAPEFILE", "GEO_PACKAGE", "FILE_GDB", "PERSONAL_GDB"})
    void shouldRoundTripExportPreviewAndImportAcrossAllFiveFormats(GisFormat format) throws Exception {
        // 1. 导出指定格式
        MvcResult exportResult = mockMvc.perform(get("/api/gis/parcels/export")
                        .param("format", format.name())
                        .param("targetSrid", "4490"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-EasyGis-Format", format.name()))
                .andExpect(header().string("X-EasyGis-Success-Count", "4"))
                .andReturn();

        byte[] exportedBytes = exportResult.getResponse().getContentAsByteArray();
        assertThat(exportedBytes).isNotEmpty();

        if (format == GisFormat.SHAPEFILE) {
            String fieldMappingHeader = exportResult.getResponse().getHeader("X-EasyGis-Field-Mapping");
            assertThat(fieldMappingHeader).contains("SURVEY_REGION_CODE");
        }

        String uploadName = fileNameFor(format);
        MockMultipartFile uploadFile = new MockMultipartFile("file", uploadName, "application/octet-stream", exportedBytes);

        // 2. 元数据预览
        MvcResult previewResult = mockMvc.perform(multipart("/api/gis/preview").file(uploadFile))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.format").value(format.name()))
                .andExpect(jsonPath("$.data.layers.length()").value(1))
                .andExpect(jsonPath("$.data.layers[0].featureCount").value(4))
                .andReturn();
        JsonNode previewJson = objectMapper.readTree(previewResult.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(previewJson.at("/data/layers/0/fields").isArray()).isTrue();

        // 3. 清空后回导，验证内联字典、日期、自定义 upperTrim SPI 转换器与 @GisIgnore
        MockMultipartFile reimportFile = new MockMultipartFile("file", uploadName, "application/octet-stream", exportedBytes);
        mockMvc.perform(multipart("/api/gis/parcels/import")
                        .file(reimportFile)
                        .param("replaceExisting", "true")
                        .param("batchSize", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.readResult.successCount").value(4))
                .andExpect(jsonPath("$.data.readResult.errorCount").value(0))
                .andExpect(jsonPath("$.data.currentStoredCount").value(4));

        List<LandParcel> restored = repository.findAllParcels();
        assertThat(restored).hasSize(4);
        LandParcel first = restored.get(0);
        assertThat(first.getId()).isEqualTo("DLTB-001");
        assertThat(first.getLandType()).isEqualTo("农用地");
        assertThat(first.getRegionCode()).isEqualTo("GD-GZ-TH");
        assertThat(first.getSurveyDate().toString()).isEqualTo("2026-03-15");
        assertThat(first.getGeometry()).isNotNull();
        assertThat(first.getInternalMemo()).isNull();
    }

    @Test
    void shouldFilterByCqlAndBBoxAndTransformCrsOnImport() throws Exception {
        byte[] geoJsonBytes = mockMvc.perform(get("/api/gis/parcels/export")
                        .param("format", "GEO_JSON")
                        .param("targetSrid", "4490"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray();

        // DLTB-003 (36800, 南沙 22.78) 与 DLTB-004 (21450, 番禺 22.93) 满足 TBMJ > 15000；
        // BBox 框选番禺附近仅命中 DLTB-004，同时重投影至 EPSG:4547（CGCS2000 3度带高斯投影，X/Y 为大数值米坐标）
        MockMultipartFile uploadFile = new MockMultipartFile("file", "parcels.geojson", "application/geo+json", geoJsonBytes);
        mockMvc.perform(multipart("/api/gis/parcels/import")
                        .file(uploadFile)
                        .param("cqlFilter", "TBMJ > 15000")
                        .param("bbox", "113.35,22.90,113.45,23.00")
                        .param("bboxSrid", "4490")
                        .param("targetSrid", "4547")
                        .param("replaceExisting", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.readResult.successCount").value(1))
                .andExpect(jsonPath("$.data.readResult.filteredOutCount").value(3))
                .andExpect(jsonPath("$.data.currentStoredCount").value(1));

        LandParcel parcel = repository.findAllParcels().get(0);
        assertThat(parcel.getId()).isEqualTo("DLTB-004");
        assertThat(parcel.getGeometry().getSRID()).isEqualTo(4547);
        assertThat(parcel.getGeometry().getCentroid().getX()).isGreaterThan(100_000.0);
    }

    @Test
    void shouldCollectRowErrorsUnderSkipCollectStrategy() throws Exception {
        String geoJsonWithBadRow = """
                {
                  "type": "FeatureCollection",
                  "name": "DLTB",
                  "features": [
                    {
                      "type": "Feature",
                      "geometry": {"type": "Polygon", "coordinates": [[[113.32,23.12],[113.33,23.12],[113.33,23.13],[113.32,23.13],[113.32,23.12]]]},
                      "properties": {"BSM": "OK-1", "DLMC": "正常地块", "DLBM": "1", "TBMJ": 100.0, "DCRQ": "2026-07-01", "SURVEY_REGION_CODE": "gd-01"}
                    },
                    {
                      "type": "Feature",
                      "geometry": {"type": "Polygon", "coordinates": [[[113.34,23.12],[113.35,23.12],[113.35,23.13],[113.34,23.13],[113.34,23.12]]]},
                      "properties": {"BSM": "BAD-2", "DLMC": "错行地块", "DLBM": "2", "TBMJ": 200.0, "DCRQ": "not-a-valid-date", "SURVEY_REGION_CODE": "gd-02"}
                    }
                  ]
                }
                """;
        MockMultipartFile file = new MockMultipartFile(
                "file", "bad-row.geojson", "application/geo+json", geoJsonWithBadRow.getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/gis/parcels/import")
                        .file(file)
                        .param("errorStrategy", "SKIP_COLLECT")
                        .param("replaceExisting", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.readResult.successCount").value(1))
                .andExpect(jsonPath("$.data.readResult.errorCount").value(1))
                .andExpect(jsonPath("$.data.readResult.errorReport.items.length()").value(1));
    }

    @Test
    void shouldSupportDynamicMapExportWithYamlStaticMappingAndRuntimeMappingTemplateImport() throws Exception {
        // 1. 命中 application.yml 第 3 级静态映射（layerName = STATIC_PARCEL），导出默认内存动态记录
        DynamicExportRequest req = new DynamicExportRequest();
        req.setFormat(GisFormat.GEO_JSON);
        req.setLayerName("STATIC_PARCEL");
        req.setSourceSrid(4490);

        byte[] exported = mockMvc.perform(post("/api/gis/dynamic/export")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(header().string("X-EasyGis-Success-Count", "2"))
                .andReturn()
                .getResponse()
                .getContentAsByteArray();

        String geoJsonText = new String(exported, StandardCharsets.UTF_8);
        assertThat(geoJsonText).contains("\"BSM\":\"DYN-001\"").contains("\"DLBM\":\"1\"");

        // 2. 使用第 1 级运行时 MappingTemplate JSON 反向导入并自定义字段别名与字典
        MappingTemplate template = new MappingTemplate();
        template.setName("custom-dynamic-template");
        template.setGeometryField("geom");
        template.setFields(List.of(
                FieldMappingRule.of("BSM", "parcelCode"),
                FieldMappingRule.of("DLMC", "parcelTitle"),
                FieldMappingRule.of("DLBM", "landCategory").dictionary(Map.of("1", "农用地", "2", "建设用地"))
        ));
        String templateJson = MappingTemplateCodec.toJson(template);

        MockMultipartFile uploadFile = new MockMultipartFile("file", "static-parcel.geojson", "application/geo+json", exported);
        mockMvc.perform(multipart("/api/gis/dynamic/import")
                        .file(uploadFile)
                        .param("mappingTemplateJson", templateJson)
                        .param("saveToMemory", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.readResult.successCount").value(2))
                .andExpect(jsonPath("$.data.sampleRecords[0].parcelCode").value("DYN-001"))
                .andExpect(jsonPath("$.data.sampleRecords[0].landCategory").value("农用地"));
    }

    @ParameterizedTest
    @EnumSource(value = GisFormat.class, names = {"GEO_PACKAGE", "SHAPEFILE", "FILE_GDB", "PERSONAL_GDB"})
    void shouldExportMultiLayerAndVerifyBothLayersInPreview(GisFormat format) throws Exception {
        byte[] multiLayerBytes = mockMvc.perform(get("/api/gis/export/multi-layer")
                        .param("format", format.name())
                        .param("targetSrid", "4490"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-EasyGis-Format", format.name()))
                .andExpect(header().string("X-EasyGis-Success-Count", "7"))
                .andReturn()
                .getResponse()
                .getContentAsByteArray();

        MockMultipartFile uploadFile = new MockMultipartFile(
                "file", fileNameFor(format), "application/octet-stream", multiLayerBytes);

        MvcResult previewResult = mockMvc.perform(multipart("/api/gis/preview").file(uploadFile))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.layers.length()").value(2))
                .andReturn();

        JsonNode layers = objectMapper.readTree(previewResult.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .at("/data/layers");
        Set<String> layerNames = Set.of(layers.get(0).path("layerName").asText(), layers.get(1).path("layerName").asText());
        assertThat(layerNames).containsExactlyInAnyOrder("DLTB", "JCD");
    }

    @Test
    void shouldConvertMultiLayerGeoPackageToShapefileWithCrsTransform() throws Exception {
        byte[] gpkgBytes = mockMvc.perform(get("/api/gis/export/multi-layer")
                        .param("format", "GEO_PACKAGE")
                        .param("targetSrid", "4490"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray();

        MockMultipartFile gpkgFile = new MockMultipartFile("file", "source.gpkg", "application/geopackage+sqlite3", gpkgBytes);
        byte[] shpZipBytes = mockMvc.perform(multipart("/api/gis/convert")
                        .file(gpkgFile)
                        .param("targetFormat", "SHAPEFILE")
                        .param("targetSrid", "4326"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-EasyGis-Format", "SHAPEFILE"))
                .andExpect(header().string("X-EasyGis-Success-Count", "7"))
                .andReturn()
                .getResponse()
                .getContentAsByteArray();

        MockMultipartFile shpZipFile = new MockMultipartFile("file", "converted-shp.zip", "application/zip", shpZipBytes);
        MvcResult preview = mockMvc.perform(multipart("/api/gis/preview").file(shpZipFile))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.format").value("SHAPEFILE"))
                .andExpect(jsonPath("$.data.layers.length()").value(2))
                .andReturn();

        JsonNode layers = objectMapper.readTree(preview.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .at("/data/layers");
        Set<String> names = Set.of(layers.get(0).path("layerName").asText(), layers.get(1).path("layerName").asText())
                .stream().map(String::toUpperCase).collect(Collectors.toSet());
        assertThat(names).containsExactlyInAnyOrder("DLTB", "JCD");
    }

    @Test
    void shouldReturnUnifiedErrorWhenStrictShpFieldNameStrategyRejectsLongField() throws Exception {
        mockMvc.perform(get("/api/gis/parcels/export")
                        .param("format", "SHAPEFILE")
                        .param("shpFieldNameStrategy", "STRICT"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    void shouldExposeSwaggerOpenApiDocs() throws Exception {
        MvcResult result = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn();

        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(body)
                .contains("/api/gis/preview")
                .contains("/api/gis/parcels/import")
                .contains("/api/gis/parcels/export")
                .contains("/api/gis/dynamic/import")
                .contains("/api/gis/dynamic/export")
                .contains("/api/gis/export/multi-layer")
                .contains("/api/gis/convert");
    }

    private static String fileNameFor(GisFormat format) {
        return switch (format) {
            case GEO_JSON -> "parcels.geojson";
            case SHAPEFILE -> "parcels-shp.zip";
            case GEO_PACKAGE -> "parcels.gpkg";
            case FILE_GDB -> "parcels-gdb.zip";
            case PERSONAL_GDB -> "parcels.mdb";
            case AUTO -> "parcels.bin";
        };
    }
}
