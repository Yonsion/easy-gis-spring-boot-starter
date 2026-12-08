package com.yonsion.easygis.demo.dto;

import com.yonsion.easygis.model.GisFormat;
import com.yonsion.easygis.model.ShpFieldNameStrategy;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.util.Map;

/**
 * 动态 Map 模式导出请求体，支持传入 {@code MappingTemplate} JSON 模板与自定义记录列表。
 */
@Schema(description = "动态 Map 导出请求参数")
public class DynamicExportRequest {

    @Schema(description = "目标导出格式（GEO_JSON / SHAPEFILE / GEO_PACKAGE / FILE_GDB / PERSONAL_GDB）",
            defaultValue = "GEO_JSON")
    private GisFormat format = GisFormat.GEO_JSON;

    @Schema(description = "导出图层名（与 application.yml 中 STATIC_PARCEL 一致时自动命中第 3 级静态映射）",
            defaultValue = "STATIC_PARCEL")
    private String layerName = "STATIC_PARCEL";

    @Schema(description = "源数据坐标系 SRID", defaultValue = "4490")
    private Integer sourceSrid = 4490;

    @Schema(description = "目标导出坐标系 SRID（留空则保持与 sourceSrid 一致）", example = "4490")
    private Integer targetSrid;

    @Schema(description = "输出字符编码（如 UTF-8、GBK）", defaultValue = "UTF-8")
    private String charset = "UTF-8";

    @Schema(description = "Shapefile 10 字节字段名治理策略", defaultValue = "AUTO_TRUNCATE_DEDUP")
    private ShpFieldNameStrategy shpFieldNameStrategy = ShpFieldNameStrategy.AUTO_TRUNCATE_DEDUP;

    @Schema(description = "可选：MappingTemplate JSON 字符串（第 1 级运行时显式映射，优先级最高）")
    private String mappingTemplateJson;

    @Schema(description = "可选：待导出的动态记录列表；留空时默认导出内存中当前的动态记录")
    private List<Map<String, Object>> records;

    public GisFormat getFormat() {
        return format;
    }

    public void setFormat(GisFormat format) {
        this.format = format;
    }

    public String getLayerName() {
        return layerName;
    }

    public void setLayerName(String layerName) {
        this.layerName = layerName;
    }

    public Integer getSourceSrid() {
        return sourceSrid;
    }

    public void setSourceSrid(Integer sourceSrid) {
        this.sourceSrid = sourceSrid;
    }

    public Integer getTargetSrid() {
        return targetSrid;
    }

    public void setTargetSrid(Integer targetSrid) {
        this.targetSrid = targetSrid;
    }

    public String getCharset() {
        return charset;
    }

    public void setCharset(String charset) {
        this.charset = charset;
    }

    public ShpFieldNameStrategy getShpFieldNameStrategy() {
        return shpFieldNameStrategy;
    }

    public void setShpFieldNameStrategy(ShpFieldNameStrategy shpFieldNameStrategy) {
        this.shpFieldNameStrategy = shpFieldNameStrategy;
    }

    public String getMappingTemplateJson() {
        return mappingTemplateJson;
    }

    public void setMappingTemplateJson(String mappingTemplateJson) {
        this.mappingTemplateJson = mappingTemplateJson;
    }

    public List<Map<String, Object>> getRecords() {
        return records;
    }

    public void setRecords(List<Map<String, Object>> records) {
        this.records = records;
    }
}
