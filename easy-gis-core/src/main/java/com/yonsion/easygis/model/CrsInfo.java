package com.yonsion.easygis.model;

/**
 * 空间参考坐标系元数据。
 */
public record CrsInfo(
        Integer srid,
        String authority,
        String name,
        String wkt
) {
    public static CrsInfo ofSrid(int srid) {
        return new CrsInfo(srid, "EPSG", "EPSG:" + srid, null);
    }

    public static CrsInfo unknown() {
        return new CrsInfo(null, null, null, null);
    }

    public boolean isDefined() {
        return (srid != null && srid > 0) || (wkt != null && !wkt.isBlank());
    }
}
