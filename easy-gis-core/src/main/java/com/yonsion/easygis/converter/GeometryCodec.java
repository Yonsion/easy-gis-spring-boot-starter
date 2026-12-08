package com.yonsion.easygis.converter;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yonsion.easygis.exception.GisConversionException;
import com.yonsion.easygis.model.GeometryFormat;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryCollection;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.LinearRing;
import org.locationtech.jts.geom.MultiLineString;
import org.locationtech.jts.geom.MultiPoint;
import org.locationtech.jts.geom.MultiPolygon;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.Polygon;
import org.locationtech.jts.io.ParseException;
import org.locationtech.jts.io.WKBReader;
import org.locationtech.jts.io.WKBWriter;
import org.locationtech.jts.io.WKTReader;
import org.locationtech.jts.io.WKTWriter;

import java.io.IOException;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;

/**
 * 纯 Java 双向几何编解码工具，支持 JTS Geometry、WKT、GeoJSON（RFC 7946）与 WKB 互转。
 */
public final class GeometryCodec {

    private static final GeometryFactory GEOMETRY_FACTORY = new GeometryFactory();
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private GeometryCodec() {
    }

    public static GeometryFactory geometryFactory() {
        return GEOMETRY_FACTORY;
    }

    public static Geometry toJts(Object raw, GeometryFormat formatHint) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof Geometry g) {
            return g;
        }
        if (raw instanceof byte[] bytes) {
            return fromWkb(bytes);
        }
        if (raw instanceof String str) {
            String trimmed = str.trim();
            if (trimmed.isEmpty()) {
                return null;
            }
            if (formatHint == GeometryFormat.GEO_JSON || (formatHint == GeometryFormat.AUTO && trimmed.startsWith("{"))) {
                return fromGeoJson(trimmed);
            }
            return fromWkt(trimmed);
        }
        throw new GisConversionException("geometry", raw,
                "Unsupported geometry input type: " + raw.getClass().getName());
    }

    public static Object fromJts(Geometry geometry, Class<?> targetType, GeometryFormat formatHint) {
        if (geometry == null) {
            return null;
        }
        if (targetType == null || targetType == Object.class || Geometry.class.isAssignableFrom(targetType)) {
            if (targetType != null && !targetType.isInstance(geometry)) {
                Geometry adapted = adaptGeometrySubtype(geometry, targetType);
                if (adapted != null) {
                    return adapted;
                }
                throw new GisConversionException("geometry", geometry.getGeometryType(),
                        "Cannot assign JTS " + geometry.getGeometryType() + " to " + targetType.getSimpleName());
            }
            return geometry;
        }
        if (targetType == byte[].class || formatHint == GeometryFormat.WKB) {
            return toWkb(geometry);
        }
        if (targetType == String.class) {
            if (formatHint == GeometryFormat.GEO_JSON) {
                return toGeoJson(geometry);
            }
            return toWkt(geometry);
        }
        throw new GisConversionException("geometry", geometry.getGeometryType(),
                "Unsupported target Java type for geometry: " + targetType.getName());
    }

    private static Geometry adaptGeometrySubtype(Geometry geometry, Class<?> targetType) {
        if (targetType == MultiPolygon.class && geometry instanceof Polygon p) {
            MultiPolygon mp = GEOMETRY_FACTORY.createMultiPolygon(new Polygon[]{p});
            mp.setSRID(geometry.getSRID());
            return mp;
        }
        if (targetType == MultiLineString.class && geometry instanceof LineString ls) {
            MultiLineString mls = GEOMETRY_FACTORY.createMultiLineString(new LineString[]{ls});
            mls.setSRID(geometry.getSRID());
            return mls;
        }
        if (targetType == MultiPoint.class && geometry instanceof Point pt) {
            MultiPoint mpt = GEOMETRY_FACTORY.createMultiPoint(new Point[]{pt});
            mpt.setSRID(geometry.getSRID());
            return mpt;
        }
        if (targetType == Polygon.class && geometry instanceof MultiPolygon mp && mp.getNumGeometries() == 1) {
            Geometry g = mp.getGeometryN(0);
            g.setSRID(geometry.getSRID());
            return g;
        }
        if (targetType == LineString.class && geometry instanceof MultiLineString mls && mls.getNumGeometries() == 1) {
            Geometry g = mls.getGeometryN(0);
            g.setSRID(geometry.getSRID());
            return g;
        }
        if (targetType == Point.class && geometry instanceof MultiPoint mpt && mpt.getNumGeometries() == 1) {
            Geometry g = mpt.getGeometryN(0);
            g.setSRID(geometry.getSRID());
            return g;
        }
        return null;
    }

    public static Geometry fromWkt(String wkt) {
        try {
            return new WKTReader(GEOMETRY_FACTORY).read(wkt);
        } catch (ParseException e) {
            throw new GisConversionException("geometry", wkt, "Invalid WKT geometry: " + e.getMessage(), e);
        }
    }

    public static String toWkt(Geometry geometry) {
        return new WKTWriter().write(geometry);
    }

    public static Geometry fromWkb(byte[] wkb) {
        try {
            return new WKBReader(GEOMETRY_FACTORY).read(wkb);
        } catch (ParseException e) {
            throw new GisConversionException("geometry", "<wkb:" + wkb.length + "B>",
                    "Invalid WKB geometry: " + e.getMessage(), e);
        }
    }

    public static byte[] toWkb(Geometry geometry) {
        int dim = hasZ(geometry) ? 3 : 2;
        return new WKBWriter(dim, false).write(geometry);
    }

    public static Geometry fromGeoJson(String json) {
        try {
            JsonNode node = OBJECT_MAPPER.readTree(json);
            return fromGeoJsonNode(node);
        } catch (IOException e) {
            throw new GisConversionException("geometry", json, "Invalid GeoJSON geometry: " + e.getMessage(), e);
        }
    }

    public static Geometry fromGeoJsonNode(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        String type = node.path("type").asText("");
        JsonNode coords = node.get("coordinates");
        return switch (type) {
            case "Point" -> {
                if (coords == null || coords.isEmpty()) {
                    yield GEOMETRY_FACTORY.createPoint();
                }
                yield GEOMETRY_FACTORY.createPoint(readCoord(coords));
            }
            case "MultiPoint" -> {
                Coordinate[] pts = readCoordArray(coords);
                Point[] points = new Point[pts.length];
                for (int i = 0; i < pts.length; i++) {
                    points[i] = GEOMETRY_FACTORY.createPoint(pts[i]);
                }
                yield GEOMETRY_FACTORY.createMultiPoint(points);
            }
            case "LineString" -> GEOMETRY_FACTORY.createLineString(readCoordArray(coords));
            case "MultiLineString" -> {
                List<LineString> lines = new ArrayList<>();
                if (coords != null && coords.isArray()) {
                    for (JsonNode lineNode : coords) {
                        lines.add(GEOMETRY_FACTORY.createLineString(readCoordArray(lineNode)));
                    }
                }
                yield GEOMETRY_FACTORY.createMultiLineString(lines.toArray(new LineString[0]));
            }
            case "Polygon" -> readPolygon(coords);
            case "MultiPolygon" -> {
                List<Polygon> polys = new ArrayList<>();
                if (coords != null && coords.isArray()) {
                    for (JsonNode polyNode : coords) {
                        polys.add(readPolygon(polyNode));
                    }
                }
                yield GEOMETRY_FACTORY.createMultiPolygon(polys.toArray(new Polygon[0]));
            }
            case "GeometryCollection" -> {
                JsonNode geomsNode = node.get("geometries");
                List<Geometry> geoms = new ArrayList<>();
                if (geomsNode != null && geomsNode.isArray()) {
                    for (JsonNode child : geomsNode) {
                        Geometry g = fromGeoJsonNode(child);
                        if (g != null) {
                            geoms.add(g);
                        }
                    }
                }
                yield GEOMETRY_FACTORY.createGeometryCollection(geoms.toArray(new Geometry[0]));
            }
            default -> throw new GisConversionException("geometry", type, "Unsupported GeoJSON geometry type: " + type);
        };
    }

    public static String toGeoJson(Geometry geometry) {
        if (geometry == null) {
            return null;
        }
        try (StringWriter sw = new StringWriter();
             JsonGenerator gen = OBJECT_MAPPER.getFactory().createGenerator(sw)) {
            writeGeoJsonGeometry(gen, geometry);
            gen.flush();
            return sw.toString();
        } catch (IOException e) {
            throw new GisConversionException("geometry", geometry.getGeometryType(),
                    "Failed to serialize geometry to GeoJSON: " + e.getMessage(), e);
        }
    }

    public static void writeGeoJsonGeometry(JsonGenerator gen, Geometry geometry) throws IOException {
        if (geometry == null) {
            gen.writeNull();
            return;
        }
        gen.writeStartObject();
        if (geometry instanceof Point p) {
            gen.writeStringField("type", "Point");
            gen.writeFieldName("coordinates");
            if (p.isEmpty()) {
                gen.writeStartArray();
                gen.writeEndArray();
            } else {
                writeCoord(gen, p.getCoordinate());
            }
        } else if (geometry instanceof MultiPoint mp) {
            gen.writeStringField("type", "MultiPoint");
            gen.writeFieldName("coordinates");
            gen.writeStartArray();
            for (int i = 0; i < mp.getNumGeometries(); i++) {
                writeCoord(gen, mp.getGeometryN(i).getCoordinate());
            }
            gen.writeEndArray();
        } else if (geometry instanceof LineString ls) {
            gen.writeStringField("type", "LineString");
            gen.writeFieldName("coordinates");
            writeCoordArray(gen, ls.getCoordinates());
        } else if (geometry instanceof MultiLineString mls) {
            gen.writeStringField("type", "MultiLineString");
            gen.writeFieldName("coordinates");
            gen.writeStartArray();
            for (int i = 0; i < mls.getNumGeometries(); i++) {
                writeCoordArray(gen, mls.getGeometryN(i).getCoordinates());
            }
            gen.writeEndArray();
        } else if (geometry instanceof Polygon poly) {
            gen.writeStringField("type", "Polygon");
            gen.writeFieldName("coordinates");
            writePolygonCoords(gen, poly);
        } else if (geometry instanceof MultiPolygon mp) {
            gen.writeStringField("type", "MultiPolygon");
            gen.writeFieldName("coordinates");
            gen.writeStartArray();
            for (int i = 0; i < mp.getNumGeometries(); i++) {
                writePolygonCoords(gen, (Polygon) mp.getGeometryN(i));
            }
            gen.writeEndArray();
        } else if (geometry instanceof GeometryCollection gc) {
            gen.writeStringField("type", "GeometryCollection");
            gen.writeArrayFieldStart("geometries");
            for (int i = 0; i < gc.getNumGeometries(); i++) {
                writeGeoJsonGeometry(gen, gc.getGeometryN(i));
            }
            gen.writeEndArray();
        } else {
            throw new GisConversionException("geometry", geometry.getGeometryType(),
                    "Unsupported JTS geometry class: " + geometry.getClass().getName());
        }
        gen.writeEndObject();
    }

    private static Polygon readPolygon(JsonNode ringsNode) {
        if (ringsNode == null || !ringsNode.isArray() || ringsNode.isEmpty()) {
            return GEOMETRY_FACTORY.createPolygon();
        }
        LinearRing shell = GEOMETRY_FACTORY.createLinearRing(ensureClosed(readCoordArray(ringsNode.get(0))));
        LinearRing[] holes = new LinearRing[ringsNode.size() - 1];
        for (int i = 1; i < ringsNode.size(); i++) {
            holes[i - 1] = GEOMETRY_FACTORY.createLinearRing(ensureClosed(readCoordArray(ringsNode.get(i))));
        }
        return GEOMETRY_FACTORY.createPolygon(shell, holes);
    }

    private static Coordinate[] ensureClosed(Coordinate[] coords) {
        if (coords.length < 2) {
            return coords;
        }
        if (coords[0].equals2D(coords[coords.length - 1])) {
            return coords;
        }
        Coordinate[] closed = new Coordinate[coords.length + 1];
        System.arraycopy(coords, 0, closed, 0, coords.length);
        closed[coords.length] = coords[0].copy();
        return closed;
    }

    private static Coordinate[] readCoordArray(JsonNode arrayNode) {
        if (arrayNode == null || !arrayNode.isArray()) {
            return new Coordinate[0];
        }
        Coordinate[] result = new Coordinate[arrayNode.size()];
        for (int i = 0; i < arrayNode.size(); i++) {
            result[i] = readCoord(arrayNode.get(i));
        }
        return result;
    }

    private static Coordinate readCoord(JsonNode coordNode) {
        double x = coordNode.get(0).asDouble();
        double y = coordNode.get(1).asDouble();
        if (coordNode.size() >= 3 && !coordNode.get(2).isNull()) {
            return new Coordinate(x, y, coordNode.get(2).asDouble());
        }
        return new Coordinate(x, y);
    }

    private static void writePolygonCoords(JsonGenerator gen, Polygon poly) throws IOException {
        gen.writeStartArray();
        if (!poly.isEmpty()) {
            writeCoordArray(gen, poly.getExteriorRing().getCoordinates());
            for (int i = 0; i < poly.getNumInteriorRing(); i++) {
                writeCoordArray(gen, poly.getInteriorRingN(i).getCoordinates());
            }
        }
        gen.writeEndArray();
    }

    private static void writeCoordArray(JsonGenerator gen, Coordinate[] coords) throws IOException {
        gen.writeStartArray();
        for (Coordinate c : coords) {
            writeCoord(gen, c);
        }
        gen.writeEndArray();
    }

    private static void writeCoord(JsonGenerator gen, Coordinate c) throws IOException {
        gen.writeStartArray();
        gen.writeNumber(c.getX());
        gen.writeNumber(c.getY());
        if (!Double.isNaN(c.getZ())) {
            gen.writeNumber(c.getZ());
        }
        gen.writeEndArray();
    }

    private static boolean hasZ(Geometry geometry) {
        Coordinate c = geometry.getCoordinate();
        return c != null && !Double.isNaN(c.getZ());
    }
}
