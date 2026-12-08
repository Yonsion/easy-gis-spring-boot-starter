package com.yonsion.easygis.crs;

import com.yonsion.easygis.model.BoundingBox;
import com.yonsion.easygis.model.CrsInfo;
import org.locationtech.jts.geom.Geometry;

/**
 * 坐标系双向转换 SPI。
 * 默认基于 GeoTools（forceXY=true, lenient=true）实现，宿主可通过自定义实现接入高精度七参数或 PROJ/GDAL 转换。
 */
public interface CrsTransformer {

    /**
     * 将几何对象从源坐标系转换到目标 EPSG SRID。
     */
    Geometry transform(Geometry geometry, CrsInfo sourceCrs, int targetSrid);

    /**
     * 将空间外包框转换到目标坐标系。
     */
    BoundingBox transform(BoundingBox bbox, CrsInfo targetCrs);

    /**
     * 根据 SRID 生成标准 WKT 空间参考定义（用于写出 .prj 等）。
     */
    String toWkt(int srid);

    /**
     * 解析 WKT 文本并提取结构化 CRS 信息（尽量识别 EPSG SRID）。
     */
    CrsInfo parseWkt(String wkt);
}
