package com.yonsion.easygis.filter;

import com.yonsion.easygis.model.BoundingBox;

/**
 * 空间范围过滤条件（支持携带 SRID，读取时自动重投影对齐源图层坐标系做相交判断）。
 */
public record BBoxFilter(
        double minX,
        double minY,
        double maxX,
        double maxY,
        Integer srid
) {
    public static BBoxFilter of(double minX, double minY, double maxX, double maxY) {
        return new BBoxFilter(minX, minY, maxX, maxY, null);
    }

    public static BBoxFilter of(double minX, double minY, double maxX, double maxY, int srid) {
        return new BBoxFilter(minX, minY, maxX, maxY, srid);
    }

    public BoundingBox toBoundingBox() {
        return new BoundingBox(minX, minY, maxX, maxY, srid);
    }
}
