package com.yonsion.easygis.model;

/**
 * 带可选 SRID 的空间外包框范围。
 */
public record BoundingBox(
        double minX,
        double minY,
        double maxX,
        double maxY,
        Integer srid
) {
    public static BoundingBox of(double minX, double minY, double maxX, double maxY) {
        return new BoundingBox(minX, minY, maxX, maxY, null);
    }

    public static BoundingBox of(double minX, double minY, double maxX, double maxY, int srid) {
        return new BoundingBox(minX, minY, maxX, maxY, srid);
    }
}
