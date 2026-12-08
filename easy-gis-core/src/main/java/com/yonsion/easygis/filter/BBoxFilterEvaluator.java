package com.yonsion.easygis.filter;

import com.yonsion.easygis.crs.CrsTransformer;
import com.yonsion.easygis.model.BoundingBox;
import com.yonsion.easygis.model.CrsInfo;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Polygon;

/**
 * 空间范围（BBox）过滤求值器：自动将查询范围重投影对齐源图层坐标系后再执行精确相交判断。
 */
public final class BBoxFilterEvaluator {

    private static final GeometryFactory GF = new GeometryFactory();

    private final Polygon alignedBox;
    private final BoundingBox alignedEnvelope;

    private BBoxFilterEvaluator(BoundingBox alignedEnvelope) {
        this.alignedEnvelope = alignedEnvelope;
        this.alignedBox = toPolygon(alignedEnvelope);
    }

    public static BBoxFilterEvaluator prepare(BBoxFilter filter, CrsInfo layerCrs, CrsTransformer crsTransformer) {
        if (filter == null) {
            return null;
        }
        BoundingBox box = filter.toBoundingBox();
        if (crsTransformer != null && box.srid() != null && box.srid() > 0 && layerCrs != null && layerCrs.isDefined()) {
            box = crsTransformer.transform(box, layerCrs);
        }
        return new BBoxFilterEvaluator(box);
    }

    public BoundingBox getAlignedEnvelope() {
        return alignedEnvelope;
    }

    public boolean matches(Geometry geometry) {
        if (geometry == null || geometry.isEmpty()) {
            return false;
        }
        if (!geometry.getEnvelopeInternal().intersects(alignedBox.getEnvelopeInternal())) {
            return false;
        }
        return geometry.intersects(alignedBox);
    }

    private static Polygon toPolygon(BoundingBox b) {
        Coordinate[] ring = new Coordinate[]{
                new Coordinate(b.minX(), b.minY()),
                new Coordinate(b.maxX(), b.minY()),
                new Coordinate(b.maxX(), b.maxY()),
                new Coordinate(b.minX(), b.maxY()),
                new Coordinate(b.minX(), b.minY())
        };
        return GF.createPolygon(ring);
    }
}
