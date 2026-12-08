package com.yonsion.easygis.crs;

import com.yonsion.easygis.exception.GisCrsException;
import com.yonsion.easygis.model.BoundingBox;
import com.yonsion.easygis.model.CrsInfo;
import org.geotools.api.referencing.crs.CoordinateReferenceSystem;
import org.geotools.api.referencing.operation.MathTransform;
import org.geotools.geometry.jts.JTS;
import org.geotools.geometry.jts.ReferencedEnvelope;
import org.geotools.referencing.CRS;
import org.locationtech.jts.geom.Envelope;
import org.locationtech.jts.geom.Geometry;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 基于 GeoTools 的默认坐标系转换器：
 * 1. 默认强制经度在前（forceXY = true，Lon/Lat 轴序统一）；
 * 2. 默认启用宽松基准面转换（lenient = true），允许无七参数近似转换；
 * 3. 内置 MathTransform 并发缓存，提升大批量流式转换吞吐。
 */
public class GeoToolsCrsTransformer implements CrsTransformer {

    private final boolean forceXy;
    private final boolean lenient;
    private final Map<String, CoordinateReferenceSystem> crsCache = new ConcurrentHashMap<>();
    private final Map<TransformKey, MathTransform> transformCache = new ConcurrentHashMap<>();

    public GeoToolsCrsTransformer() {
        this(true, true);
    }

    public GeoToolsCrsTransformer(boolean forceXy, boolean lenient) {
        this.forceXy = forceXy;
        this.lenient = lenient;
        if (forceXy) {
            System.setProperty("org.geotools.referencing.forceXY", "true");
        }
    }

    public boolean isForceXy() {
        return forceXy;
    }

    public boolean isLenient() {
        return lenient;
    }

    @Override
    public Geometry transform(Geometry geometry, CrsInfo sourceCrs, int targetSrid) {
        if (geometry == null || targetSrid <= 0) {
            return geometry;
        }
        if (sourceCrs == null || !sourceCrs.isDefined()) {
            throw new GisCrsException("源坐标系缺失且未配置 defaultSourceSrid，无法重投影到 EPSG:" + targetSrid);
        }
        if (sourceCrs.srid() != null && sourceCrs.srid() == targetSrid) {
            Geometry copy = geometry.copy();
            copy.setSRID(targetSrid);
            return copy;
        }
        try {
            CoordinateReferenceSystem src = resolveCrs(sourceCrs);
            CoordinateReferenceSystem dst = decodeSrid(targetSrid);
            if (CRS.equalsIgnoreMetadata(src, dst)) {
                Geometry copy = geometry.copy();
                copy.setSRID(targetSrid);
                return copy;
            }
            MathTransform mt = findMathTransform(src, dst);
            Geometry transformed = JTS.transform(geometry, mt);
            transformed.setSRID(targetSrid);
            return transformed;
        } catch (GisCrsException e) {
            throw e;
        } catch (Exception e) {
            throw new GisCrsException("坐标系转换失败（目标 EPSG:" + targetSrid + "）: " + e.getMessage(), e);
        }
    }

    @Override
    public BoundingBox transform(BoundingBox bbox, CrsInfo targetCrs) {
        if (bbox == null || targetCrs == null || !targetCrs.isDefined()) {
            return bbox;
        }
        if (bbox.srid() == null || bbox.srid() <= 0) {
            return bbox;
        }
        if (targetCrs.srid() != null && bbox.srid().equals(targetCrs.srid())) {
            return bbox;
        }
        try {
            CoordinateReferenceSystem src = decodeSrid(bbox.srid());
            CoordinateReferenceSystem dst = resolveCrs(targetCrs);
            if (CRS.equalsIgnoreMetadata(src, dst)) {
                return bbox;
            }
            ReferencedEnvelope env = new ReferencedEnvelope(bbox.minX(), bbox.maxX(), bbox.minY(), bbox.maxY(), src);
            ReferencedEnvelope transformed = env.transform(dst, true);
            return new BoundingBox(
                    transformed.getMinX(),
                    transformed.getMinY(),
                    transformed.getMaxX(),
                    transformed.getMaxY(),
                    targetCrs.srid()
            );
        } catch (Exception e) {
            // 尝试退回到 JTS Envelope 转换
            try {
                CoordinateReferenceSystem src = decodeSrid(bbox.srid());
                CoordinateReferenceSystem dst = resolveCrs(targetCrs);
                MathTransform mt = findMathTransform(src, dst);
                Envelope out = JTS.transform(new Envelope(bbox.minX(), bbox.maxX(), bbox.minY(), bbox.maxY()), mt);
                return new BoundingBox(out.getMinX(), out.getMinY(), out.getMaxX(), out.getMaxY(), targetCrs.srid());
            } catch (Exception ex) {
                throw new GisCrsException("BBox 坐标系转换失败: " + ex.getMessage(), ex);
            }
        }
    }

    @Override
    public String toWkt(int srid) {
        if (srid <= 0) {
            return null;
        }
        return decodeSrid(srid).toWKT();
    }

    @Override
    public CrsInfo parseWkt(String wkt) {
        if (wkt == null || wkt.isBlank()) {
            return CrsInfo.unknown();
        }
        try {
            CoordinateReferenceSystem crs = CRS.parseWKT(wkt);
            return fromGeoToolsCrs(crs, wkt);
        } catch (Exception e) {
            return new CrsInfo(null, null, null, wkt);
        }
    }

    public CoordinateReferenceSystem decodeSrid(int srid) {
        String key = "EPSG:" + srid + ":" + forceXy;
        return crsCache.computeIfAbsent(key, k -> {
            try {
                return CRS.decode("EPSG:" + srid, forceXy);
            } catch (Exception e) {
                throw new GisCrsException("无法解析坐标系 EPSG:" + srid, e);
            }
        });
    }

    public CoordinateReferenceSystem resolveCrs(CrsInfo crsInfo) {
        if (crsInfo == null || !crsInfo.isDefined()) {
            throw new GisCrsException("坐标系信息为空");
        }
        if (crsInfo.srid() != null && crsInfo.srid() > 0) {
            return decodeSrid(crsInfo.srid());
        }
        String wkt = crsInfo.wkt();
        return crsCache.computeIfAbsent("WKT:" + wkt, k -> {
            try {
                return CRS.parseWKT(wkt);
            } catch (Exception e) {
                throw new GisCrsException("解析 WKT 坐标系失败: " + e.getMessage(), e);
            }
        });
    }

    public static CrsInfo fromGeoToolsCrs(CoordinateReferenceSystem crs, String rawWkt) {
        if (crs == null) {
            return CrsInfo.unknown();
        }
        Integer srid = null;
        try {
            srid = CRS.lookupEpsgCode(crs, true);
        } catch (Exception ignored) {
        }
        String name = crs.getName() != null ? crs.getName().getCode() : null;
        String wkt = (rawWkt != null && !rawWkt.isBlank()) ? rawWkt : crs.toWKT();
        String authority = srid != null ? "EPSG" : null;
        return new CrsInfo(srid, authority, name, wkt);
    }

    private MathTransform findMathTransform(CoordinateReferenceSystem src, CoordinateReferenceSystem dst) {
        TransformKey key = new TransformKey(src.toWKT(), dst.toWKT(), lenient);
        return transformCache.computeIfAbsent(key, k -> {
            try {
                return CRS.findMathTransform(src, dst, lenient);
            } catch (Exception e) {
                throw new GisCrsException("无法构建坐标转换矩阵: " + e.getMessage(), e);
            }
        });
    }

    private record TransformKey(String srcWkt, String dstWkt, boolean lenient) {
        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof TransformKey that)) return false;
            return lenient == that.lenient
                    && Objects.equals(srcWkt, that.srcWkt)
                    && Objects.equals(dstWkt, that.dstWkt);
        }
    }
}
