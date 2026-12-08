package com.yonsion.easygis.driver.mdb;

import com.yonsion.easygis.exception.GisDriverException;
import org.locationtech.jts.algorithm.Orientation;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.CoordinateArrays;
import org.locationtech.jts.geom.Envelope;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.LinearRing;
import org.locationtech.jts.geom.MultiLineString;
import org.locationtech.jts.geom.MultiPoint;
import org.locationtech.jts.geom.MultiPolygon;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.Polygon;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/**
 * 纯 Java ESRI Shape BLOB 二进制编解码器（Personal GDB .mdb 的 Shape/OLE 字段标准格式，小端序）。
 * 完整支持 Point / PolyLine / Polygon / MultiPoint 及其 Z / M 变体，严格遵循 ESRI 外环顺时针、内洞逆时针约定。
 */
public final class EsriShapeBlobCodec {

    public static final int SHAPE_NULL = 0;
    public static final int SHAPE_POINT = 1;
    public static final int SHAPE_POLYLINE = 3;
    public static final int SHAPE_POLYGON = 5;
    public static final int SHAPE_MULTIPOINT = 8;
    public static final int SHAPE_POINT_Z = 11;
    public static final int SHAPE_POLYLINE_Z = 13;
    public static final int SHAPE_POLYGON_Z = 15;
    public static final int SHAPE_MULTIPOINT_Z = 18;
    public static final int SHAPE_POINT_M = 21;
    public static final int SHAPE_POLYLINE_M = 23;
    public static final int SHAPE_POLYGON_M = 25;
    public static final int SHAPE_MULTIPOINT_M = 28;

    private static final GeometryFactory GF = new GeometryFactory();

    private EsriShapeBlobCodec() {
    }

    /**
     * 将 Personal GDB 的 Shape 二进制 BLOB 解码为 JTS {@link Geometry}。
     */
    public static Geometry decode(byte[] blob) {
        if (blob == null || blob.length < 4) {
            return null;
        }
        ByteBuffer buf = ByteBuffer.wrap(blob).order(ByteOrder.LITTLE_ENDIAN);
        int rawType = buf.getInt();
        int baseType = rawType & 0xFF;

        return switch (baseType) {
            case SHAPE_NULL -> null;
            case SHAPE_POINT -> decodePoint(buf, false);
            case SHAPE_POINT_Z -> decodePoint(buf, true);
            case SHAPE_POINT_M -> decodePoint(buf, false);
            case SHAPE_MULTIPOINT -> decodeMultiPoint(buf, false);
            case SHAPE_MULTIPOINT_Z -> decodeMultiPoint(buf, true);
            case SHAPE_MULTIPOINT_M -> decodeMultiPoint(buf, false);
            case SHAPE_POLYLINE -> decodePolyLine(buf, false);
            case SHAPE_POLYLINE_Z -> decodePolyLine(buf, true);
            case SHAPE_POLYLINE_M -> decodePolyLine(buf, false);
            case SHAPE_POLYGON -> decodePolygon(buf, false);
            case SHAPE_POLYGON_Z -> decodePolygon(buf, true);
            case SHAPE_POLYGON_M -> decodePolygon(buf, false);
            default -> throw new GisDriverException("不支持的 ESRI Shape BLOB 类型码: " + rawType);
        };
    }

    /**
     * 将 JTS {@link Geometry} 编码为 ESRI Shape 二进制 BLOB（小端序）。
     */
    public static byte[] encode(Geometry geometry) {
        if (geometry == null || geometry.isEmpty()) {
            ByteBuffer buf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN);
            buf.putInt(SHAPE_NULL);
            return buf.array();
        }
        boolean hasZ = hasZ(geometry);
        if (geometry instanceof Point p) {
            return encodePoint(p, hasZ);
        }
        if (geometry instanceof MultiPoint mp) {
            return encodeMultiPoint(mp, hasZ);
        }
        if (geometry instanceof LineString ls) {
            return encodePolyLine(List.of(ls), hasZ);
        }
        if (geometry instanceof MultiLineString mls) {
            List<LineString> lines = new ArrayList<>();
            for (int i = 0; i < mls.getNumGeometries(); i++) {
                lines.add((LineString) mls.getGeometryN(i));
            }
            return encodePolyLine(lines, hasZ);
        }
        if (geometry instanceof Polygon poly) {
            return encodePolygons(List.of(poly), hasZ);
        }
        if (geometry instanceof MultiPolygon mp) {
            List<Polygon> polys = new ArrayList<>();
            for (int i = 0; i < mp.getNumGeometries(); i++) {
                polys.add((Polygon) mp.getGeometryN(i));
            }
            return encodePolygons(polys, hasZ);
        }
        throw new GisDriverException("无法编码为 ESRI Shape BLOB 的几何类型: " + geometry.getGeometryType());
    }

    /**
     * 将 JTS 几何类映射为 ArcGIS GDB_GeomColumns 的 ShapeType 数值编码。
     */
    public static int toGdbGeomColumnShapeType(Class<? extends Geometry> geomClass) {
        if (geomClass == null) {
            return 4; // Polygon 默认
        }
        if (Point.class.isAssignableFrom(geomClass)) {
            return 1;
        }
        if (MultiPoint.class.isAssignableFrom(geomClass)) {
            return 2;
        }
        if (LineString.class.isAssignableFrom(geomClass) || MultiLineString.class.isAssignableFrom(geomClass)) {
            return 3;
        }
        return 4; // Polygon / MultiPolygon
    }

    private static Point decodePoint(ByteBuffer buf, boolean hasZ) {
        double x = buf.getDouble();
        double y = buf.getDouble();
        if (hasZ && buf.remaining() >= 8) {
            double z = buf.getDouble();
            return GF.createPoint(new Coordinate(x, y, z));
        }
        return GF.createPoint(new Coordinate(x, y));
    }

    private static MultiPoint decodeMultiPoint(ByteBuffer buf, boolean hasZ) {
        skipBBox(buf);
        int numPoints = buf.getInt();
        Coordinate[] coords = readCoords(buf, numPoints);
        if (hasZ) {
            readZValues(buf, coords);
        }
        Point[] pts = new Point[coords.length];
        for (int i = 0; i < coords.length; i++) {
            pts[i] = GF.createPoint(coords[i]);
        }
        return GF.createMultiPoint(pts);
    }

    private static Geometry decodePolyLine(ByteBuffer buf, boolean hasZ) {
        skipBBox(buf);
        int numParts = buf.getInt();
        int numPoints = buf.getInt();
        int[] parts = readIntArray(buf, numParts);
        Coordinate[] coords = readCoords(buf, numPoints);
        if (hasZ) {
            readZValues(buf, coords);
        }
        List<LineString> lines = new ArrayList<>(numParts);
        for (int p = 0; p < numParts; p++) {
            int start = parts[p];
            int end = (p + 1 < numParts) ? parts[p + 1] : numPoints;
            if (end - start >= 2) {
                Coordinate[] seg = new Coordinate[end - start];
                System.arraycopy(coords, start, seg, 0, seg.length);
                lines.add(GF.createLineString(seg));
            }
        }
        if (lines.size() == 1) {
            return lines.get(0);
        }
        return GF.createMultiLineString(lines.toArray(new LineString[0]));
    }

    private static Geometry decodePolygon(ByteBuffer buf, boolean hasZ) {
        skipBBox(buf);
        int numParts = buf.getInt();
        int numPoints = buf.getInt();
        int[] parts = readIntArray(buf, numParts);
        Coordinate[] coords = readCoords(buf, numPoints);
        if (hasZ) {
            readZValues(buf, coords);
        }

        List<LinearRing> shells = new ArrayList<>();
        List<LinearRing> holes = new ArrayList<>();
        for (int p = 0; p < numParts; p++) {
            int start = parts[p];
            int end = (p + 1 < numParts) ? parts[p + 1] : numPoints;
            if (end - start < 4) {
                continue;
            }
            Coordinate[] ringCoords = new Coordinate[end - start];
            System.arraycopy(coords, start, ringCoords, 0, ringCoords.length);
            ringCoords = ensureClosed(ringCoords);
            LinearRing ring = GF.createLinearRing(ringCoords);
            // ESRI 规范：顺时针为外环，逆时针为内洞
            if (Orientation.isCCW(ringCoords)) {
                holes.add(ring);
            } else {
                shells.add(ring);
            }
        }

        if (shells.isEmpty() && !holes.isEmpty()) {
            // 兜底：若输入数据环方向不规范导致全部判为逆时针，则视为外环处理
            shells.addAll(holes);
            holes.clear();
        }
        if (shells.isEmpty()) {
            return GF.createPolygon();
        }

        List<List<LinearRing>> holesByShell = new ArrayList<>(shells.size());
        List<Polygon> shellPolys = new ArrayList<>(shells.size());
        for (LinearRing shell : shells) {
            holesByShell.add(new ArrayList<>());
            shellPolys.add(GF.createPolygon(shell));
        }

        for (LinearRing hole : holes) {
            int bestShellIdx = -1;
            double smallestArea = Double.POSITIVE_INFINITY;
            Point probe = GF.createPoint(hole.getCoordinateN(0));
            for (int i = 0; i < shellPolys.size(); i++) {
                Polygon sp = shellPolys.get(i);
                if (sp.getEnvelopeInternal().contains(hole.getEnvelopeInternal()) && sp.covers(probe)) {
                    double area = sp.getArea();
                    if (area < smallestArea) {
                        smallestArea = area;
                        bestShellIdx = i;
                    }
                }
            }
            if (bestShellIdx >= 0) {
                holesByShell.get(bestShellIdx).add(hole);
            } else {
                // 未归属任何外环的独立环退化为外环
                shells.add(hole);
                holesByShell.add(new ArrayList<>());
                shellPolys.add(GF.createPolygon(hole));
            }
        }

        List<Polygon> result = new ArrayList<>(shells.size());
        for (int i = 0; i < shells.size(); i++) {
            List<LinearRing> hs = holesByShell.get(i);
            result.add(GF.createPolygon(shells.get(i), hs.toArray(new LinearRing[0])));
        }
        if (result.size() == 1) {
            return result.get(0);
        }
        return GF.createMultiPolygon(result.toArray(new Polygon[0]));
    }

    private static byte[] encodePoint(Point p, boolean hasZ) {
        int size = hasZ ? (4 + 32) : (4 + 16);
        ByteBuffer buf = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
        buf.putInt(hasZ ? SHAPE_POINT_Z : SHAPE_POINT);
        buf.putDouble(p.getX());
        buf.putDouble(p.getY());
        if (hasZ) {
            buf.putDouble(Double.isNaN(p.getCoordinate().getZ()) ? 0.0 : p.getCoordinate().getZ());
            buf.putDouble(0.0);
        }
        return buf.array();
    }

    private static byte[] encodeMultiPoint(MultiPoint mp, boolean hasZ) {
        Coordinate[] coords = mp.getCoordinates();
        int n = coords.length;
        int size = 4 + 32 + 4 + n * 16 + (hasZ ? (16 + n * 8) : 0);
        ByteBuffer buf = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
        buf.putInt(hasZ ? SHAPE_MULTIPOINT_Z : SHAPE_MULTIPOINT);
        writeEnvelope(buf, mp.getEnvelopeInternal());
        buf.putInt(n);
        for (Coordinate c : coords) {
            buf.putDouble(c.getX());
            buf.putDouble(c.getY());
        }
        if (hasZ) {
            writeZArray(buf, coords);
        }
        return buf.array();
    }

    private static byte[] encodePolyLine(List<LineString> lines, boolean hasZ) {
        List<Coordinate[]> parts = new ArrayList<>();
        Envelope env = new Envelope();
        int totalPoints = 0;
        for (LineString ls : lines) {
            if (!ls.isEmpty()) {
                Coordinate[] cs = ls.getCoordinates();
                parts.add(cs);
                totalPoints += cs.length;
                env.expandToInclude(ls.getEnvelopeInternal());
            }
        }
        return encodeParts(hasZ ? SHAPE_POLYLINE_Z : SHAPE_POLYLINE, env, parts, totalPoints, hasZ);
    }

    private static byte[] encodePolygons(List<Polygon> polygons, boolean hasZ) {
        List<Coordinate[]> rings = new ArrayList<>();
        Envelope env = new Envelope();
        int totalPoints = 0;
        for (Polygon poly : polygons) {
            if (poly.isEmpty()) {
                continue;
            }
            env.expandToInclude(poly.getEnvelopeInternal());
            Coordinate[] shell = ensureClosed(poly.getExteriorRing().getCoordinates());
            // 外环必须为顺时针（CW）
            if (Orientation.isCCW(shell)) {
                shell = CoordinateArrays.copyDeep(shell);
                CoordinateArrays.reverse(shell);
            }
            rings.add(shell);
            totalPoints += shell.length;

            for (int i = 0; i < poly.getNumInteriorRing(); i++) {
                Coordinate[] hole = ensureClosed(poly.getInteriorRingN(i).getCoordinates());
                // 内洞必须为逆时针（CCW）
                if (!Orientation.isCCW(hole)) {
                    hole = CoordinateArrays.copyDeep(hole);
                    CoordinateArrays.reverse(hole);
                }
                rings.add(hole);
                totalPoints += hole.length;
            }
        }
        return encodeParts(hasZ ? SHAPE_POLYGON_Z : SHAPE_POLYGON, env, rings, totalPoints, hasZ);
    }

    private static byte[] encodeParts(int shapeType,
                                      Envelope env,
                                      List<Coordinate[]> parts,
                                      int totalPoints,
                                      boolean hasZ) {
        int numParts = parts.size();
        int size = 4 + 32 + 4 + 4 + numParts * 4 + totalPoints * 16 + (hasZ ? (16 + totalPoints * 8) : 0);
        ByteBuffer buf = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
        buf.putInt(shapeType);
        writeEnvelope(buf, env);
        buf.putInt(numParts);
        buf.putInt(totalPoints);

        int offset = 0;
        for (Coordinate[] part : parts) {
            buf.putInt(offset);
            offset += part.length;
        }
        Coordinate[] all = new Coordinate[totalPoints];
        int idx = 0;
        for (Coordinate[] part : parts) {
            for (Coordinate c : part) {
                buf.putDouble(c.getX());
                buf.putDouble(c.getY());
                all[idx++] = c;
            }
        }
        if (hasZ) {
            writeZArray(buf, all);
        }
        return buf.array();
    }

    private static void skipBBox(ByteBuffer buf) {
        buf.position(buf.position() + 32);
    }

    private static int[] readIntArray(ByteBuffer buf, int count) {
        int[] arr = new int[count];
        for (int i = 0; i < count; i++) {
            arr[i] = buf.getInt();
        }
        return arr;
    }

    private static Coordinate[] readCoords(ByteBuffer buf, int count) {
        Coordinate[] coords = new Coordinate[count];
        for (int i = 0; i < count; i++) {
            double x = buf.getDouble();
            double y = buf.getDouble();
            coords[i] = new Coordinate(x, y);
        }
        return coords;
    }

    private static void readZValues(ByteBuffer buf, Coordinate[] coords) {
        if (buf.remaining() < 16 + coords.length * 8) {
            return;
        }
        buf.getDouble(); // zMin
        buf.getDouble(); // zMax
        for (Coordinate c : coords) {
            c.setZ(buf.getDouble());
        }
    }

    private static void writeEnvelope(ByteBuffer buf, Envelope env) {
        if (env == null || env.isNull()) {
            buf.putDouble(0.0);
            buf.putDouble(0.0);
            buf.putDouble(0.0);
            buf.putDouble(0.0);
        } else {
            buf.putDouble(env.getMinX());
            buf.putDouble(env.getMinY());
            buf.putDouble(env.getMaxX());
            buf.putDouble(env.getMaxY());
        }
    }

    private static void writeZArray(ByteBuffer buf, Coordinate[] coords) {
        double minZ = Double.POSITIVE_INFINITY;
        double maxZ = Double.NEGATIVE_INFINITY;
        for (Coordinate c : coords) {
            double z = Double.isNaN(c.getZ()) ? 0.0 : c.getZ();
            minZ = Math.min(minZ, z);
            maxZ = Math.max(maxZ, z);
        }
        buf.putDouble(coords.length == 0 ? 0.0 : minZ);
        buf.putDouble(coords.length == 0 ? 0.0 : maxZ);
        for (Coordinate c : coords) {
            buf.putDouble(Double.isNaN(c.getZ()) ? 0.0 : c.getZ());
        }
    }

    private static Coordinate[] ensureClosed(Coordinate[] coords) {
        if (coords.length < 2 || coords[0].equals2D(coords[coords.length - 1])) {
            return coords;
        }
        Coordinate[] closed = new Coordinate[coords.length + 1];
        System.arraycopy(coords, 0, closed, 0, coords.length);
        closed[coords.length] = coords[0].copy();
        return closed;
    }

    private static boolean hasZ(Geometry g) {
        Coordinate c = g.getCoordinate();
        return c != null && !Double.isNaN(c.getZ());
    }
}
