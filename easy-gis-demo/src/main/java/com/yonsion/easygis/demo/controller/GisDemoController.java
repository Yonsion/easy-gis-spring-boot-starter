package com.yonsion.easygis.demo.controller;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yonsion.easygis.demo.dto.DynamicExportRequest;
import com.yonsion.easygis.demo.dto.ExportPayload;
import com.yonsion.easygis.demo.dto.ImportSummary;
import com.yonsion.easygis.demo.model.LandParcel;
import com.yonsion.easygis.demo.model.SurveyPoint;
import com.yonsion.easygis.demo.repository.InMemoryGisRepository;
import com.yonsion.easygis.demo.service.GisDemoService;
import com.yonsion.easygis.demo.web.ApiResponse;
import com.yonsion.easygis.model.ErrorStrategy;
import com.yonsion.easygis.model.GisDatasetMetadata;
import com.yonsion.easygis.model.GisFormat;
import com.yonsion.easygis.model.ShpFieldNameStrategy;
import com.yonsion.easygis.model.WriteResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * EasyGIS Web 联调测试控制器，覆盖元数据预览、强类型 POJO 导入导出、动态 Map + MappingTemplate、
 * 多图层联合导出、格式与坐标系直转，以及内存示例数据查询与重置。
 */
@RestController
@RequestMapping("/api/gis")
@Tag(name = "EasyGIS 导入导出联调接口", description = "完整覆盖 easy-gis-spring-boot-starter 的双向 GIS 读写能力")
public class GisDemoController {

    private final GisDemoService gisDemoService;
    private final InMemoryGisRepository repository;
    private final ObjectMapper objectMapper;

    public GisDemoController(GisDemoService gisDemoService,
                             InMemoryGisRepository repository,
                             ObjectMapper objectMapper) {
        this.gisDemoService = gisDemoService;
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    @PostMapping(value = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            summary = "1. GIS 文件元数据预览",
            description = "上传任意支持格式（.geojson / .shp.zip / .gpkg / .gdb.zip / .mdb），返回图层列表、几何类型、要素数、外包范围、CRS 与字段 Schema。"
    )
    public ApiResponse<GisDatasetMetadata> preview(
            @Parameter(description = "待预览的 GIS 文件", required = true)
            @RequestPart("file") MultipartFile file,
            @Parameter(description = "可选格式提示（默认 AUTO 自动探测）")
            @RequestParam(value = "format", required = false, defaultValue = "AUTO") GisFormat format,
            @Parameter(description = "可选字符编码（如 UTF-8、GBK）")
            @RequestParam(value = "charset", required = false) String charset
    ) {
        return ApiResponse.ok(gisDemoService.preview(file, format, charset));
    }

    @PostMapping(value = "/parcels/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            summary = "2. 强类型 POJO 流式导入（LandParcel）",
            description = "演示注解映射、双向内联字典、日期格式、自定义 upperTrim SPI 转换器、CRS 转换、ECQL 属性过滤、BBox 空间过滤及错行收集报告。"
    )
    public ApiResponse<ImportSummary> importParcels(
            @Parameter(description = "待导入的 GIS 文件（GeoJSON / SHP.zip / GPKG / FileGDB.zip / MDB）", required = true)
            @RequestPart("file") MultipartFile file,
            @Parameter(description = "指定读取的图层名（留空则按 @GisTable 或首图层自动匹配）")
            @RequestParam(value = "layer", required = false) String layer,
            @Parameter(description = "可选字符编码（如 UTF-8、GBK）")
            @RequestParam(value = "charset", required = false) String charset,
            @Parameter(description = "缺 .prj 时的兜底源坐标系 SRID，如 4490")
            @RequestParam(value = "defaultSourceSrid", required = false) Integer defaultSourceSrid,
            @Parameter(description = "导入目标坐标系 SRID（如 4490 / 4326 / 4547），自动完成坐标重投影")
            @RequestParam(value = "targetSrid", required = false) Integer targetSrid,
            @Parameter(description = "ECQL 属性过滤表达式，如：TBMJ > 15000")
            @RequestParam(value = "cqlFilter", required = false) String cqlFilter,
            @Parameter(description = "空间范围 BBox 过滤，格式 'minX,minY,maxX,maxY'，如：113.30,23.10,113.36,23.15")
            @RequestParam(value = "bbox", required = false) String bbox,
            @Parameter(description = "BBox 坐标系 SRID（留空默认与源图层一致，支持跨 CRS 自动对齐）")
            @RequestParam(value = "bboxSrid", required = false) Integer bboxSrid,
            @Parameter(description = "错误处理策略：FAIL_FAST（遇错即停）或 SKIP_COLLECT（跳过并收集错行报告）")
            @RequestParam(value = "errorStrategy", required = false, defaultValue = "SKIP_COLLECT") ErrorStrategy errorStrategy,
            @Parameter(description = "流式分批每批记录数")
            @RequestParam(value = "batchSize", required = false, defaultValue = "500") int batchSize,
            @Parameter(description = "是否清空原有内存地块数据再写入（默认 false 为合并更新）")
            @RequestParam(value = "replaceExisting", required = false, defaultValue = "false") boolean replaceExisting
    ) {
        return ApiResponse.ok(gisDemoService.importParcels(
                file, layer, charset, defaultSourceSrid, targetSrid,
                cqlFilter, bbox, bboxSrid, errorStrategy, batchSize, replaceExisting
        ));
    }

    @GetMapping("/parcels/export")
    @Operation(
            summary = "3. 强类型 POJO 单图层分页流式导出",
            description = "将内存中的 LandParcel 集合以分页流式方式导出为指定 GIS 格式；导出 Shapefile 时在响应头 X-EasyGis-Field-Mapping 返回 10 字节截断对照表。"
    )
    public ResponseEntity<byte[]> exportParcels(
            @Parameter(description = "目标导出格式（GEO_JSON / SHAPEFILE / GEO_PACKAGE / FILE_GDB / PERSONAL_GDB）")
            @RequestParam(value = "format", defaultValue = "GEO_JSON") GisFormat format,
            @Parameter(description = "目标导出坐标系 SRID（如 4490 / 4326 / 4547 / 3857）")
            @RequestParam(value = "targetSrid", required = false, defaultValue = "4490") Integer targetSrid,
            @Parameter(description = "输出字符编码（如 UTF-8、GBK）")
            @RequestParam(value = "charset", required = false, defaultValue = "UTF-8") String charset,
            @Parameter(description = "Shapefile 10 字节字段名策略（AUTO_TRUNCATE_DEDUP / STRICT）")
            @RequestParam(value = "shpFieldNameStrategy", required = false, defaultValue = "AUTO_TRUNCATE_DEDUP")
            ShpFieldNameStrategy shpFieldNameStrategy
    ) {
        ExportPayload payload = gisDemoService.exportParcels(format, targetSrid, charset, shpFieldNameStrategy);
        return toFileResponse(payload);
    }

    @PostMapping(value = "/dynamic/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            summary = "4. 动态 Map 模式导入（支持 MappingTemplate JSON）",
            description = "免 POJO 导入为 Map<String, Object>，支持通过 mappingTemplateJson 动态指定字段映射、内联字典与自定义转换器。"
    )
    public ApiResponse<ImportSummary> importDynamic(
            @Parameter(description = "待导入的 GIS 文件", required = true)
            @RequestPart("file") MultipartFile file,
            @Parameter(description = "可选图层名（若与 application.yml 中 STATIC_PARCEL 一致则命中第 3 级静态映射）")
            @RequestParam(value = "layer", required = false) String layer,
            @Parameter(description = "可选字符编码")
            @RequestParam(value = "charset", required = false) String charset,
            @Parameter(description = "可选目标坐标系 SRID")
            @RequestParam(value = "targetSrid", required = false) Integer targetSrid,
            @Parameter(description = "可选 MappingTemplate JSON 字符串（第 1 级运行时显式映射）")
            @RequestParam(value = "mappingTemplateJson", required = false) String mappingTemplateJson,
            @Parameter(description = "错误处理策略")
            @RequestParam(value = "errorStrategy", required = false, defaultValue = "SKIP_COLLECT") ErrorStrategy errorStrategy,
            @Parameter(description = "是否保存到内存动态记录仓库（供 /dynamic/export 直接回测导出）")
            @RequestParam(value = "saveToMemory", required = false, defaultValue = "true") boolean saveToMemory
    ) {
        return ApiResponse.ok(gisDemoService.importDynamic(
                file, layer, charset, targetSrid, mappingTemplateJson, errorStrategy, saveToMemory
        ));
    }

    @PostMapping("/dynamic/export")
    @Operation(
            summary = "5. 动态 Map 模式导出（支持 MappingTemplate JSON 或静态 YAML 映射）",
            description = "免 POJO 导出动态 Map 数据；records 留空时默认导出当前内存中的动态示例记录，可传入与导入相同的 MappingTemplate JSON 双向复用。"
    )
    public ResponseEntity<byte[]> exportDynamic(
            @RequestBody(required = false) DynamicExportRequest request
    ) {
        ExportPayload payload = gisDemoService.exportDynamic(request);
        return toFileResponse(payload);
    }

    @GetMapping("/export/multi-layer")
    @Operation(
            summary = "6. 多图层联合导出（地块 Polygon + 监测点 WKT Point）",
            description = "使用 try-with-resources GisWriter 一次性将 DLTB（地块多边形）与 JCD（监测点）写入同一个输出容器（.gpkg / .gdb.zip / .shp.zip / .mdb / geojson.zip）。"
    )
    public ResponseEntity<byte[]> exportMultiLayer(
            @Parameter(description = "目标容器格式（推荐 GEO_PACKAGE / FILE_GDB / SHAPEFILE / PERSONAL_GDB / GEO_JSON）")
            @RequestParam(value = "format", defaultValue = "GEO_PACKAGE") GisFormat format,
            @Parameter(description = "目标导出坐标系 SRID")
            @RequestParam(value = "targetSrid", required = false, defaultValue = "4490") Integer targetSrid,
            @Parameter(description = "输出字符编码")
            @RequestParam(value = "charset", required = false, defaultValue = "UTF-8") String charset,
            @Parameter(description = "Shapefile 10 字节字段名策略")
            @RequestParam(value = "shpFieldNameStrategy", required = false, defaultValue = "AUTO_TRUNCATE_DEDUP")
            ShpFieldNameStrategy shpFieldNameStrategy
    ) {
        ExportPayload payload = gisDemoService.exportMultiLayer(format, targetSrid, charset, shpFieldNameStrategy);
        return toFileResponse(payload);
    }

    @PostMapping(value = "/convert", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            summary = "7. 五格式互通与坐标系直转",
            description = "上传任意支持格式，按目标 format（及可选 targetSrid、cqlFilter、bbox）直接转换并下载；多图层源文件不指定 sourceLayer 时自动保留所有图层。"
    )
    public ResponseEntity<byte[]> convert(
            @Parameter(description = "源 GIS 文件", required = true)
            @RequestPart("file") MultipartFile file,
            @Parameter(description = "目标导出格式（GEO_JSON / SHAPEFILE / GEO_PACKAGE / FILE_GDB / PERSONAL_GDB）", required = true)
            @RequestParam("targetFormat") GisFormat targetFormat,
            @Parameter(description = "可选：只转换指定源图层；留空则转换全部图层")
            @RequestParam(value = "sourceLayer", required = false) String sourceLayer,
            @Parameter(description = "可选：单图层转换时重命名目标图层")
            @RequestParam(value = "targetLayer", required = false) String targetLayer,
            @Parameter(description = "可选：缺 .prj 时的兜底源坐标系 SRID")
            @RequestParam(value = "defaultSourceSrid", required = false) Integer defaultSourceSrid,
            @Parameter(description = "可选：目标坐标系 SRID（如 4490 -> 4547 或 3857）")
            @RequestParam(value = "targetSrid", required = false) Integer targetSrid,
            @Parameter(description = "可选：源文件字符编码")
            @RequestParam(value = "sourceCharset", required = false) String sourceCharset,
            @Parameter(description = "可选：目标文件字符编码")
            @RequestParam(value = "targetCharset", required = false, defaultValue = "UTF-8") String targetCharset,
            @Parameter(description = "可选：ECQL 属性过滤")
            @RequestParam(value = "cqlFilter", required = false) String cqlFilter,
            @Parameter(description = "可选：空间范围过滤 'minX,minY,maxX,maxY'")
            @RequestParam(value = "bbox", required = false) String bbox,
            @Parameter(description = "可选：BBox 坐标系 SRID")
            @RequestParam(value = "bboxSrid", required = false) Integer bboxSrid,
            @Parameter(description = "Shapefile 10 字节字段名策略")
            @RequestParam(value = "shpFieldNameStrategy", required = false, defaultValue = "AUTO_TRUNCATE_DEDUP")
            ShpFieldNameStrategy shpFieldNameStrategy
    ) {
        ExportPayload payload = gisDemoService.convert(
                file, targetFormat, sourceLayer, targetLayer,
                defaultSourceSrid, targetSrid, sourceCharset, targetCharset,
                cqlFilter, bbox, bboxSrid, shpFieldNameStrategy
        );
        return toFileResponse(payload);
    }

    @GetMapping("/parcels")
    @Operation(summary = "查询当前内存中的地块列表（DLTB）")
    public ApiResponse<List<LandParcel>> listParcels() {
        return ApiResponse.ok(repository.findAllParcels());
    }

    @GetMapping("/points")
    @Operation(summary = "查询当前内存中的监测点列表（JCD）")
    public ApiResponse<List<SurveyPoint>> listPoints() {
        return ApiResponse.ok(repository.findAllPoints());
    }

    @GetMapping("/dynamic")
    @Operation(summary = "查询当前内存中的动态 Map 记录列表")
    public ApiResponse<List<Map<String, Object>>> listDynamicRecords() {
        return ApiResponse.ok(repository.findDynamicRecords());
    }

    @PostMapping("/reset")
    @Operation(summary = "一键重置所有预置示例数据", description = "恢复默认预置的 4 条地块、3 条监测点与 2 条动态记录。")
    public ApiResponse<Map<String, Integer>> reset() {
        repository.reset();
        Map<String, Integer> counts = new LinkedHashMap<>();
        counts.put("parcels", repository.findAllParcels().size());
        counts.put("points", repository.findAllPoints().size());
        counts.put("dynamicRecords", repository.findDynamicRecords().size());
        return ApiResponse.ok("示例数据已重置", counts);
    }

    private ResponseEntity<byte[]> toFileResponse(ExportPayload payload) {
        WriteResult wr = payload.writeResult();
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(payload.mediaType());
        headers.setContentLength(payload.content().length);
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename(payload.fileName(), StandardCharsets.UTF_8)
                .build());
        headers.add("X-EasyGis-Format", wr.format().name());
        headers.add("X-EasyGis-Success-Count", String.valueOf(wr.successCount()));
        headers.add("X-EasyGis-Error-Count", String.valueOf(wr.errorCount()));
        headers.add("X-EasyGis-Elapsed-Ms", String.valueOf(payload.elapsedMs()));
        if (!wr.layerSuccessCounts().isEmpty()) {
            headers.add("X-EasyGis-Layer-Counts", toCompactJson(wr.layerSuccessCounts()));
        }
        if (!wr.fieldNameMapping().isEmpty()) {
            headers.add("X-EasyGis-Field-Mapping", toCompactJson(wr.fieldNameMapping()));
        }
        return ResponseEntity.ok().headers(headers).body(payload.content());
    }

    private String toCompactJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            return "{}";
        }
    }
}
