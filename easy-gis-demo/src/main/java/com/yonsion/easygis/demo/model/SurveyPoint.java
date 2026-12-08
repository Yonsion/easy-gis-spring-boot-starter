package com.yonsion.easygis.demo.model;

import com.yonsion.easygis.annotation.GisField;
import com.yonsion.easygis.annotation.GisGeometry;
import com.yonsion.easygis.annotation.GisId;
import com.yonsion.easygis.annotation.GisTable;
import com.yonsion.easygis.demo.converter.UpperTrimStringConverter;
import com.yonsion.easygis.model.GeometryFormat;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;

/**
 * 监测点实体（演示 WKT {@link String} 几何绑定、与 {@link LandParcel} 配合做多图层导出）。
 */
@GisTable(layer = "JCD", srid = 4490, charset = "UTF-8")
@Schema(description = "野外监测点实体（图层 JCD，演示 WKT 字符串几何绑定）")
public class SurveyPoint {

    @GisId
    @GisField(value = "POINT_ID", length = 32, nullable = false, order = 1)
    @Schema(description = "监测点编号", example = "JCD-001")
    private String pointId;

    @GisField(value = "STATION_NO", converter = UpperTrimStringConverter.NAME, length = 32, order = 2)
    @Schema(description = "站号编码（经 upperTrim SPI 转换）", example = "ST-GZ-01")
    private String stationCode;

    @GisField(value = "ELEVATION", precision = 2, order = 3)
    @Schema(description = "高程（米）", example = "42.8")
    private Double elevation;

    @GisField(value = "CHECK_DATE", format = "yyyy-MM-dd", length = 16, order = 4)
    @Schema(description = "巡检日期", example = "2026-06-20")
    private LocalDate checkDate;

    @GisGeometry(value = "geom", srid = 4490, format = GeometryFormat.WKT)
    @Schema(description = "监测点 WKT 几何字符串", example = "POINT (113.3245 23.1291)")
    private String geometryWkt;

    public SurveyPoint() {
    }

    public SurveyPoint(String pointId, String stationCode, Double elevation, LocalDate checkDate, String geometryWkt) {
        this.pointId = pointId;
        this.stationCode = stationCode;
        this.elevation = elevation;
        this.checkDate = checkDate;
        this.geometryWkt = geometryWkt;
    }

    public String getPointId() {
        return pointId;
    }

    public void setPointId(String pointId) {
        this.pointId = pointId;
    }

    public String getStationCode() {
        return stationCode;
    }

    public void setStationCode(String stationCode) {
        this.stationCode = stationCode;
    }

    public Double getElevation() {
        return elevation;
    }

    public void setElevation(Double elevation) {
        this.elevation = elevation;
    }

    public LocalDate getCheckDate() {
        return checkDate;
    }

    public void setCheckDate(LocalDate checkDate) {
        this.checkDate = checkDate;
    }

    public String getGeometryWkt() {
        return geometryWkt;
    }

    public void setGeometryWkt(String geometryWkt) {
        this.geometryWkt = geometryWkt;
    }
}
