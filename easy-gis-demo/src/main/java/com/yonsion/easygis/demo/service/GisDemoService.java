package com.yonsion.easygis.demo.service;

import com.yonsion.easygis.GisReadBuilder;
import com.yonsion.easygis.GisWriteBuilder;
import com.yonsion.easygis.autoconfigure.EasyGisTemplate;
import com.yonsion.easygis.autoconfigure.GisMetadataService;
import com.yonsion.easygis.autoconfigure.web.SpringGisInputSources;
import com.yonsion.easygis.demo.dto.DynamicExportRequest;
import com.yonsion.easygis.demo.dto.ExportPayload;
import com.yonsion.easygis.demo.dto.ImportSummary;
import com.yonsion.easygis.demo.model.LandParcel;
import com.yonsion.easygis.demo.model.SurveyPoint;
import com.yonsion.easygis.demo.repository.InMemoryGisRepository;
import com.yonsion.easygis.engine.GisWriter;
import com.yonsion.easygis.engine.WriteLayerSpec;
import com.yonsion.easygis.filter.BBoxFilter;
import com.yonsion.easygis.io.GisInputSource;
import com.yonsion.easygis.mapping.MappingTemplate;
import com.yonsion.easygis.mapping.MappingTemplateCodec;
import com.yonsion.easygis.model.ErrorStrategy;
import com.yonsion.easygis.model.GisDatasetMetadata;
import com.yonsion.easygis.model.GisFormat;
import com.yonsion.easygis.model.GisLayerMetadata;
import com.yonsion.easygis.model.ReadResult;
import com.yonsion.easygis.model.ShpFieldNameStrategy;
import com.yonsion.easygis.model.WriteResult;
import org.locationtech.jts.geom.Point;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * EasyGIS Web 联调核心服务层，封装元数据预览、POJO 读写、动态 Map + MappingTemplate、
 * 多图层联合导出及五格式互通直转逻辑。
 */
@Service
public class GisDemoService {

    private static final int EXPORT_PAGE_SIZE = 2;

    private final EasyGisTemplate easyGisTemplate;
    private final GisMetadataService gisMetadataService;
    private final InMemoryGisRepository repository;

    public GisDemoService(EasyGisTemplate easyGisTemplate,
                          GisMetadataService gisMetadataService,
                          InMemoryGisRepository repository) {
        this.easyGisTemplate = easyGisTemplate;
        this.gisMetadataService = gisMetadataService;
        this.repository = repository;
    }

    /**
     * 1. 元数据预览（图层列表、CRS、外包范围、要素数与字段 Schema）。
     */
    public GisDatasetMetadata preview(MultipartFile file, GisFormat format, String charsetName) {
        validateFile(file);
        GisInputSource source = SpringGisInputSources.fromMultipartFile(file, format != null ? format : GisFormat.AUTO);
        Charset charset = parseCharsetOrNull(charsetName);
        if (format != null || charset != null) {
            return gisMetadataService.preview(source, format != null ? format : GisFormat.AUTO, charset);
        }
        return gisMetadataService.preview(source);
    }

    /**
     * 2. 强类型 POJO 流式分批导入（演示 ECQL、BBox、CRS 转换、错误容错收集、自定义 SPI 转换器与内联字典）。
     */
    public ImportSummary importParcels(MultipartFile file,
                                       String layer,
                                       String charsetName,
                                       Integer defaultSourceSrid,
                                       Integer targetSrid,
                                       String cqlFilter,
                                       String bbox,
                                       Integer bboxSrid,
                                       ErrorStrategy errorStrategy,
                                       int batchSize,
                                       boolean replaceExisting) {
        validateFile(file);
        long start = System.currentTimeMillis();
        if (replaceExisting) {
            repository.clearParcels();
        }

        GisReadBuilder<LandParcel> builder = easyGisTemplate
                .read(SpringGisInputSources.fromMultipartFile(file), LandParcel.class)
                .batchSize(Math.max(1, batchSize));

        if (layer != null && !layer.isBlank()) {
            builder.layer(layer);
        }
        Charset charset = parseCharsetOrNull(charsetName);
        if (charset != null) {
            builder.charset(charset);
        }
        if (defaultSourceSrid != null && defaultSourceSrid > 0) {
            builder.defaultSourceSrid(defaultSourceSrid);
        }
        if (targetSrid != null && targetSrid > 0) {
            builder.targetSrid(targetSrid);
        }
        if (cqlFilter != null && !cqlFilter.isBlank()) {
            builder.cqlFilter(cqlFilter);
        }
        BBoxFilter bboxFilter = parseBBoxFilter(bbox, bboxSrid);
        if (bboxFilter != null) {
            builder.bboxFilter(bboxFilter);
        }
        if (errorStrategy != null) {
            builder.errorStrategy(errorStrategy);
        }

        List<LandParcel> samples = new ArrayList<>();
        ReadResult result = builder.doRead(batch -> {
            repository.saveParcels(batch.records());
            for (LandParcel item : batch.records()) {
                if (samples.size() < 10) {
                    samples.add(item);
                }
            }
        });

        long elapsed = System.currentTimeMillis() - start;
        return new ImportSummary(result, elapsed, repository.findAllParcels().size(), samples);
    }

    /**
     * 3. 强类型 POJO 单图层分页流式导出（使用 BatchSupplier 分页拉取，支持五种目标格式）。
     */
    public ExportPayload exportParcels(GisFormat format,
                                       Integer targetSrid,
                                       String charsetName,
                                       ShpFieldNameStrategy shpFieldNameStrategy) {
        GisFormat effectiveFormat = requireConcreteFormat(format);
        Charset charset = parseCharsetOrDefault(charsetName, StandardCharsets.UTF_8);
        long start = System.currentTimeMillis();
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        GisWriteBuilder<LandParcel> builder = easyGisTemplate.write(out, LandParcel.class)
                .format(effectiveFormat)
                .layer("DLTB")
                .sourceSrid(4490)
                .targetSrid(targetSrid != null && targetSrid > 0 ? targetSrid : 4490)
                .charset(charset);

        if (shpFieldNameStrategy != null) {
            builder.shpFieldNameStrategy(shpFieldNameStrategy);
        }

        WriteResult writeResult = builder.doWrite(pageIndex -> repository.findParcelsPage(pageIndex, EXPORT_PAGE_SIZE));
        long elapsed = System.currentTimeMillis() - start;
        return buildExportPayload("parcels", effectiveFormat, false, out.toByteArray(), writeResult, elapsed);
    }

    /**
     * 4. 动态 Map 模式导入（支持前端传入 MappingTemplate JSON 模板，或未传时回退至第 3 级 YAML 静态映射 / 原样保留字段）。
     */
    public ImportSummary importDynamic(MultipartFile file,
                                       String layer,
                                       String charsetName,
                                       Integer targetSrid,
                                       String mappingTemplateJson,
                                       ErrorStrategy errorStrategy,
                                       boolean saveToMemory) {
        validateFile(file);
        long start = System.currentTimeMillis();

        GisReadBuilder<Map<String, Object>> builder = easyGisTemplate
                .readMap(SpringGisInputSources.fromMultipartFile(file));

        if (layer != null && !layer.isBlank()) {
            builder.layer(layer);
        }
        Charset charset = parseCharsetOrNull(charsetName);
        if (charset != null) {
            builder.charset(charset);
        }
        if (targetSrid != null && targetSrid > 0) {
            builder.targetSrid(targetSrid);
        }
        if (mappingTemplateJson != null && !mappingTemplateJson.isBlank()) {
            MappingTemplate template = MappingTemplateCodec.fromJson(mappingTemplateJson);
            builder.mappingTemplate(template);
        }
        if (errorStrategy != null) {
            builder.errorStrategy(errorStrategy);
        }

        List<Map<String, Object>> imported = new ArrayList<>();
        ReadResult result = builder.doRead(batch -> imported.addAll(batch.records()));
        if (saveToMemory) {
            repository.replaceDynamicRecords(imported);
        }

        List<Map<String, Object>> samples = imported.size() > 10 ? imported.subList(0, 10) : imported;
        long elapsed = System.currentTimeMillis() - start;
        return new ImportSummary(result, elapsed, repository.findDynamicRecords().size(), samples);
    }

    /**
     * 5. 动态 Map 模式导出（支持 MappingTemplate JSON 或命中 application.yml 中 STATIC_PARCEL 静态映射）。
     */
    public ExportPayload exportDynamic(DynamicExportRequest request) {
        if (request == null) {
            request = new DynamicExportRequest();
        }
        GisFormat effectiveFormat = requireConcreteFormat(request.getFormat());
        String layerName = (request.getLayerName() != null && !request.getLayerName().isBlank())
                ? request.getLayerName() : "CUSTOM_LAYER";
        Charset charset = parseCharsetOrDefault(request.getCharset(), StandardCharsets.UTF_8);
        List<Map<String, Object>> rows = (request.getRecords() != null && !request.getRecords().isEmpty())
                ? request.getRecords() : repository.findDynamicRecords();
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("没有可导出的动态记录，请在请求体传入 records 或先执行导入/重置");
        }

        long start = System.currentTimeMillis();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        GisWriteBuilder<Map<String, Object>> builder = easyGisTemplate.writeMap(out)
                .format(effectiveFormat)
                .layer(layerName)
                .sourceSrid(request.getSourceSrid() != null && request.getSourceSrid() > 0 ? request.getSourceSrid() : 4490)
                .charset(charset);

        if (request.getTargetSrid() != null && request.getTargetSrid() > 0) {
            builder.targetSrid(request.getTargetSrid());
        }
        if (request.getShpFieldNameStrategy() != null) {
            builder.shpFieldNameStrategy(request.getShpFieldNameStrategy());
        }
        if (request.getMappingTemplateJson() != null && !request.getMappingTemplateJson().isBlank()) {
            builder.mappingTemplate(MappingTemplateCodec.fromJson(request.getMappingTemplateJson()));
        }

        WriteResult writeResult = builder.doWrite(rows);
        long elapsed = System.currentTimeMillis() - start;
        return buildExportPayload("dynamic-" + layerName, effectiveFormat, false, out.toByteArray(), writeResult, elapsed);
    }

    /**
     * 6. 多图层联合导出（同时导出 DLTB 地块多边形 + JCD 监测点 WKT 点图层至同一个输出容器）。
     */
    public ExportPayload exportMultiLayer(GisFormat format,
                                          Integer targetSrid,
                                          String charsetName,
                                          ShpFieldNameStrategy shpFieldNameStrategy) {
        GisFormat effectiveFormat = requireConcreteFormat(format);
        Charset charset = parseCharsetOrDefault(charsetName, StandardCharsets.UTF_8);
        int effectiveTargetSrid = (targetSrid != null && targetSrid > 0) ? targetSrid : 4490;
        long start = System.currentTimeMillis();
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        WriteResult writeResult;
        var multiBuilder = easyGisTemplate.write(out)
                .format(effectiveFormat)
                .charset(charset);
        if (shpFieldNameStrategy != null) {
            multiBuilder.shpFieldNameStrategy(shpFieldNameStrategy);
        }

        try (GisWriter writer = multiBuilder.build()) {
            writer.write(
                    WriteLayerSpec.of("DLTB", LandParcel.class)
                            .sourceSrid(4490)
                            .targetSrid(effectiveTargetSrid)
                            .charset(charset),
                    pageIndex -> repository.findParcelsPage(pageIndex, EXPORT_PAGE_SIZE)
            );
            writer.write(
                    WriteLayerSpec.of("JCD", SurveyPoint.class)
                            .sourceSrid(4490)
                            .targetSrid(effectiveTargetSrid)
                            .charset(charset)
                            .geometryType(Point.class),
                    pageIndex -> repository.findPointsPage(pageIndex, EXPORT_PAGE_SIZE)
            );
            writeResult = writer.finish();
        }

        long elapsed = System.currentTimeMillis() - start;
        return buildExportPayload("multi-layer-gis", effectiveFormat, true, out.toByteArray(), writeResult, elapsed);
    }

    /**
     * 7. 一站式格式与坐标系直转（免 POJO：上传任意支持格式，按需过滤与重投影后直接转为目标格式下载；
     * 若源文件含多图层且未指定 sourceLayer，则自动保留所有图层多图层转出）。
     */
    public ExportPayload convert(MultipartFile file,
                                 GisFormat targetFormat,
                                 String sourceLayer,
                                 String targetLayer,
                                 Integer defaultSourceSrid,
                                 Integer targetSrid,
                                 String sourceCharsetName,
                                 String targetCharsetName,
                                 String cqlFilter,
                                 String bbox,
                                 Integer bboxSrid,
                                 ShpFieldNameStrategy shpFieldNameStrategy) {
        validateFile(file);
        GisFormat effectiveTargetFormat = requireConcreteFormat(targetFormat);
        Charset srcCharset = parseCharsetOrNull(sourceCharsetName);
        Charset dstCharset = parseCharsetOrDefault(targetCharsetName, StandardCharsets.UTF_8);
        BBoxFilter bboxFilter = parseBBoxFilter(bbox, bboxSrid);

        long start = System.currentTimeMillis();
        GisInputSource source = SpringGisInputSources.fromMultipartFile(file);
        GisDatasetMetadata metadata = (srcCharset != null)
                ? gisMetadataService.preview(source, GisFormat.AUTO, srcCharset)
                : gisMetadataService.preview(source);

        List<GisLayerMetadata> layersToConvert;
        if (sourceLayer != null && !sourceLayer.isBlank()) {
            layersToConvert = metadata.layers().stream()
                    .filter(l -> l.layerName().equalsIgnoreCase(sourceLayer))
                    .toList();
            if (layersToConvert.isEmpty()) {
                throw new IllegalArgumentException("源文件中不存在指定图层: " + sourceLayer);
            }
        } else {
            layersToConvert = metadata.layers();
        }
        if (layersToConvert.isEmpty()) {
            throw new IllegalArgumentException("源 GIS 文件未解析出任何有效图层");
        }

        boolean multiLayer = layersToConvert.size() > 1;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        var multiBuilder = easyGisTemplate.write(out)
                .format(effectiveTargetFormat)
                .charset(dstCharset);
        if (shpFieldNameStrategy != null) {
            multiBuilder.shpFieldNameStrategy(shpFieldNameStrategy);
        }

        WriteResult writeResult;
        try (GisWriter writer = multiBuilder.build()) {
            for (GisLayerMetadata layerMeta : layersToConvert) {
                GisReadBuilder<Map<String, Object>> readBuilder = easyGisTemplate
                        .readMap(SpringGisInputSources.fromMultipartFile(file))
                        .layer(layerMeta.layerName());
                if (srcCharset != null) {
                    readBuilder.charset(srcCharset);
                }
                if (defaultSourceSrid != null && defaultSourceSrid > 0) {
                    readBuilder.defaultSourceSrid(defaultSourceSrid);
                }
                if (targetSrid != null && targetSrid > 0) {
                    readBuilder.targetSrid(targetSrid);
                }
                if (cqlFilter != null && !cqlFilter.isBlank()) {
                    readBuilder.cqlFilter(cqlFilter);
                }
                if (bboxFilter != null) {
                    readBuilder.bboxFilter(bboxFilter);
                }

                List<Map<String, Object>> rows = readBuilder.doReadSync();
                String outLayerName = (!multiLayer && targetLayer != null && !targetLayer.isBlank())
                        ? targetLayer : layerMeta.layerName();
                Integer resolvedSrid = resolveConvertedSrid(targetSrid, layerMeta, defaultSourceSrid);

                WriteLayerSpec<Map<String, Object>> spec = WriteLayerSpec.ofMap(outLayerName)
                        .charset(dstCharset);
                if (resolvedSrid != null && resolvedSrid > 0) {
                    spec.sourceSrid(resolvedSrid).targetSrid(resolvedSrid);
                }
                writer.write(spec, rows);
            }
            writeResult = writer.finish();
        }

        long elapsed = System.currentTimeMillis() - start;
        String baseName = (!multiLayer && targetLayer != null && !targetLayer.isBlank())
                ? targetLayer : "converted";
        return buildExportPayload(baseName, effectiveTargetFormat, multiLayer, out.toByteArray(), writeResult, elapsed);
    }

    private static Integer resolveConvertedSrid(Integer targetSrid, GisLayerMetadata layerMeta, Integer defaultSourceSrid) {
        if (targetSrid != null && targetSrid > 0) {
            return targetSrid;
        }
        if (layerMeta.crs() != null && layerMeta.crs().srid() != null && layerMeta.crs().srid() > 0) {
            return layerMeta.crs().srid();
        }
        if (defaultSourceSrid != null && defaultSourceSrid > 0) {
            return defaultSourceSrid;
        }
        return 4490;
    }

    private static ExportPayload buildExportPayload(String baseName,
                                                    GisFormat format,
                                                    boolean multiLayer,
                                                    byte[] bytes,
                                                    WriteResult writeResult,
                                                    long elapsedMs) {
        return switch (format) {
            case GEO_JSON -> multiLayer
                    ? new ExportPayload(bytes, baseName + "-geojson.zip", MediaType.parseMediaType("application/zip"), writeResult, elapsedMs)
                    : new ExportPayload(bytes, baseName + ".geojson", MediaType.parseMediaType("application/geo+json"), writeResult, elapsedMs);
            case SHAPEFILE -> new ExportPayload(bytes, baseName + "-shp.zip", MediaType.parseMediaType("application/zip"), writeResult, elapsedMs);
            case GEO_PACKAGE -> new ExportPayload(bytes, baseName + ".gpkg", MediaType.parseMediaType("application/geopackage+sqlite3"), writeResult, elapsedMs);
            case FILE_GDB -> new ExportPayload(bytes, baseName + "-gdb.zip", MediaType.parseMediaType("application/zip"), writeResult, elapsedMs);
            case PERSONAL_GDB -> new ExportPayload(bytes, baseName + ".mdb", MediaType.parseMediaType("application/x-msaccess"), writeResult, elapsedMs);
            case AUTO -> throw new IllegalArgumentException("导出目标格式不能为 AUTO，请指定具体格式");
        };
    }

    private static GisFormat requireConcreteFormat(GisFormat format) {
        if (format == null || format == GisFormat.AUTO) {
            throw new IllegalArgumentException("导出/转换目标格式必须明确指定为 GEO_JSON / SHAPEFILE / GEO_PACKAGE / FILE_GDB / PERSONAL_GDB");
        }
        return format;
    }

    private static void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("上传的 GIS 文件不能为空");
        }
    }

    private static Charset parseCharsetOrNull(String charsetName) {
        if (charsetName == null || charsetName.isBlank()) {
            return null;
        }
        return Charset.forName(charsetName.trim());
    }

    private static Charset parseCharsetOrDefault(String charsetName, Charset defaultCharset) {
        Charset parsed = parseCharsetOrNull(charsetName);
        return parsed != null ? parsed : defaultCharset;
    }

    private static BBoxFilter parseBBoxFilter(String bbox, Integer bboxSrid) {
        if (bbox == null || bbox.isBlank()) {
            return null;
        }
        String[] parts = bbox.split(",");
        if (parts.length != 4) {
            throw new IllegalArgumentException("bbox 参数格式必须为 'minX,minY,maxX,maxY'，例如: 113.30,23.10,113.36,23.15");
        }
        try {
            double minX = Double.parseDouble(parts[0].trim());
            double minY = Double.parseDouble(parts[1].trim());
            double maxX = Double.parseDouble(parts[2].trim());
            double maxY = Double.parseDouble(parts[3].trim());
            return (bboxSrid != null && bboxSrid > 0)
                    ? BBoxFilter.of(minX, minY, maxX, maxY, bboxSrid)
                    : BBoxFilter.of(minX, minY, maxX, maxY);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("bbox 坐标数值解析失败: " + bbox, e);
        }
    }
}
