package com.yonsion.easygis.demo.model;

import com.yonsion.easygis.annotation.GisField;
import com.yonsion.easygis.annotation.GisGeometry;
import com.yonsion.easygis.annotation.GisId;
import com.yonsion.easygis.annotation.GisIgnore;
import com.yonsion.easygis.annotation.GisTable;
import com.yonsion.easygis.demo.converter.UpperTrimStringConverter;
import io.swagger.v3.oas.annotations.media.Schema;
import org.locationtech.jts.geom.Polygon;

import java.time.LocalDate;

/**
 * 地块多边形实体（演示 JTS {@link Polygon} 几何、双向内联字典、日期格式、自定义 SPI 转换器、
 * 超 10 字节字段名 SHP 截断治理及 {@link GisIgnore} 忽略字段）。
 */
@GisTable(layer = "DLTB", srid = 4490, charset = "UTF-8")
@Schema(description = "地块多边形要素实体（图层 DLTB）")
public class LandParcel {

    @GisId
    @GisField(value = "BSM", length = 32, nullable = false, order = 1)
    @Schema(description = "地块标识码", example = "DLTB-001")
    private String id;

    @GisField(value = "DLMC", length = 64, order = 2)
    @Schema(description = "地块名称", example = "天河示范农田1号")
    private String name;

    @GisField(value = "DLBM", dictionary = {"1=农用地", "2=建设用地", "3=未利用地"}, length = 16, order = 3)
    @Schema(description = "地类名称（GIS 侧自动双向映射编码 1/2/3）", example = "农用地")
    private String landType;

    @GisField(value = "TBMJ", precision = 2, order = 4)
    @Schema(description = "图斑面积（平方米）", example = "12500.5")
    private Double area;

    @GisField(value = "DCRQ", format = "yyyy-MM-dd", length = 16, order = 5)
    @Schema(description = "调查日期", example = "2026-06-15")
    private LocalDate surveyDate;

    /**
     * 故意采用 18 字节字段名 {@code SURVEY_REGION_CODE}，用于演示：
     * 1. 导出 Shapefile 时触发 DBF 10 字节自动截断去重并在响应头返回对照表；
     * 2. 回导 Shapefile 时通过 {@code aliases = {"SURVEY_REG"}} 自动识别；
     * 3. 通过自定义 Spring Bean {@code FieldConverter}（{@code upperTrim}）自动去空格转大写。
     */
    @GisField(
            value = "SURVEY_REGION_CODE",
            aliases = {"SURVEY_REG", "REGION_CODE"},
            converter = UpperTrimStringConverter.NAME,
            length = 32,
            order = 6
    )
    @Schema(description = "调查区划编码（演示 SHP 超长字段截断 + 自定义 upperTrim 转换器）", example = "GD-GZ-TH")
    private String regionCode;

    @GisGeometry(value = "geom", srid = 4490)
    @Schema(description = "地块多边形几何（JSON 序列化为 GeoJSON Geometry）")
    private Polygon geometry;

    @GisIgnore
    @Schema(description = "仅后端内部使用的备注字段（标注 @GisIgnore，不参与 GIS 导入导出）")
    private String internalMemo;

    public LandParcel() {
    }

    public LandParcel(String id,
                      String name,
                      String landType,
                      Double area,
                      LocalDate surveyDate,
                      String regionCode,
                      Polygon geometry,
                      String internalMemo) {
        this.id = id;
        this.name = name;
        this.landType = landType;
        this.area = area;
        this.surveyDate = surveyDate;
        this.regionCode = regionCode;
        this.geometry = geometry;
        this.internalMemo = internalMemo;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getLandType() {
        return landType;
    }

    public void setLandType(String landType) {
        this.landType = landType;
    }

    public Double getArea() {
        return area;
    }

    public void setArea(Double area) {
        this.area = area;
    }

    public LocalDate getSurveyDate() {
        return surveyDate;
    }

    public void setSurveyDate(LocalDate surveyDate) {
        this.surveyDate = surveyDate;
    }

    public String getRegionCode() {
        return regionCode;
    }

    public void setRegionCode(String regionCode) {
        this.regionCode = regionCode;
    }

    public Polygon getGeometry() {
        return geometry;
    }

    public void setGeometry(Polygon geometry) {
        this.geometry = geometry;
    }

    public String getInternalMemo() {
        return internalMemo;
    }

    public void setInternalMemo(String internalMemo) {
        this.internalMemo = internalMemo;
    }
}
