package com.yonsion.easygis.driver.mdb;

import com.healthmarketscience.jackcess.Column;
import com.healthmarketscience.jackcess.DataType;
import com.healthmarketscience.jackcess.Database;
import com.healthmarketscience.jackcess.DatabaseBuilder;
import com.healthmarketscience.jackcess.Row;
import com.healthmarketscience.jackcess.Table;
import com.yonsion.easygis.crs.GeoToolsCrsTransformer;
import com.yonsion.easygis.driver.CloseableIterator;
import com.yonsion.easygis.driver.DriverOptions;
import com.yonsion.easygis.driver.DriverReadRequest;
import com.yonsion.easygis.driver.GisDataReader;
import com.yonsion.easygis.exception.GisDriverException;
import com.yonsion.easygis.model.BoundingBox;
import com.yonsion.easygis.model.CrsInfo;
import com.yonsion.easygis.model.GisDatasetMetadata;
import com.yonsion.easygis.model.GisFieldSchema;
import com.yonsion.easygis.model.GisFormat;
import com.yonsion.easygis.model.GisLayerMetadata;
import com.yonsion.easygis.model.GisRecord;
import org.locationtech.jts.geom.Geometry;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * 纯 Java Personal GDB（.mdb）读取驱动（基于 Jackcess + {@link EsriShapeBlobCodec}），
 * 全平台（Linux / Windows / macOS）免 unixODBC 与 mdbtools 零原生依赖开箱即用。
 */
public class JackcessMdbDataReader implements GisDataReader {

    private final GeoToolsCrsTransformer crsParser = new GeoToolsCrsTransformer(true, true);

    @Override
    public boolean supports(GisFormat format) {
        return format == GisFormat.PERSONAL_GDB;
    }

    @Override
    public GisDatasetMetadata readMetadata(Path resolvedPath, DriverOptions options) {
        try (Database db = openReadOnly(resolvedPath)) {
            Map<Integer, CrsInfo> spatialRefs = readSpatialRefs(db);
            List<MdbLayerDescriptor> descriptors = discoverSpatialLayers(db, spatialRefs);

            List<GisLayerMetadata> layers = new ArrayList<>();
            for (MdbLayerDescriptor desc : descriptors) {
                Table table = db.getTable(desc.tableName());
                if (table == null) {
                    continue;
                }
                List<GisFieldSchema> fields = new ArrayList<>();
                for (Column col : table.getColumns()) {
                    if (col.getName().equalsIgnoreCase(desc.geomColumn())) {
                        continue;
                    }
                    Class<?> javaType = mapAccessTypeToJava(col.getType());
                    int unitLength = col.getLengthInUnits();
                    fields.add(new GisFieldSchema(
                            col.getName(),
                            col.getType().name(),
                            javaType.getName(),
                            unitLength > 0 ? unitLength : null,
                            col.getPrecision() > 0 ? (int) col.getPrecision() : null,
                            true
                    ));
                }
                layers.add(new GisLayerMetadata(
                        desc.tableName(),
                        desc.geomColumn(),
                        desc.geometryType(),
                        table.getRowCount(),
                        desc.extent(),
                        desc.crs(),
                        fields
                ));
            }
            return new GisDatasetMetadata(GisFormat.PERSONAL_GDB, resolvedPath.getFileName().toString(), layers);
        } catch (IOException e) {
            throw new GisDriverException("读取 Personal GDB (.mdb) 元数据失败: " + resolvedPath + " -> " + e.getMessage(), e);
        }
    }

    @Override
    public CloseableIterator<GisRecord> openLayer(Path resolvedPath, DriverReadRequest request) {
        Database db = null;
        boolean handedOff = false;
        try {
            db = openReadOnly(resolvedPath);
            Map<Integer, CrsInfo> spatialRefs = readSpatialRefs(db);
            List<MdbLayerDescriptor> descriptors = discoverSpatialLayers(db, spatialRefs);
            if (descriptors.isEmpty()) {
                throw new GisDriverException("Personal GDB (.mdb) 中未发现任何空间图层: " + resolvedPath);
            }
            MdbLayerDescriptor target = selectLayer(descriptors, request.layerName());
            Table table = db.getTable(target.tableName());
            if (table == null) {
                throw new GisDriverException("Personal GDB (.mdb) 中不存在数据表: " + target.tableName());
            }

            Iterator<Row> rowIter = table.iterator();
            Database finalDb = db;
            handedOff = true;
            return new CloseableIterator<>() {
                private long rowNumber = 0L;
                private boolean closed = false;

                @Override
                public boolean hasNext() {
                    if (closed) {
                        return false;
                    }
                    boolean has = rowIter.hasNext();
                    if (!has) {
                        close();
                    }
                    return has;
                }

                @Override
                public GisRecord next() {
                    if (!hasNext()) {
                        throw new NoSuchElementException();
                    }
                    Row row = rowIter.next();
                    rowNumber++;

                    Geometry geom = null;
                    Object rawShape = row.get(target.geomColumn());
                    if (rawShape instanceof byte[] bytes) {
                        geom = EsriShapeBlobCodec.decode(bytes);
                        if (geom != null && target.crs().srid() != null && target.crs().srid() > 0) {
                            geom.setSRID(target.crs().srid());
                        }
                    }

                    String fid = String.valueOf(rowNumber);
                    Map<String, Object> attrs = new LinkedHashMap<>();
                    for (Map.Entry<String, Object> e : row.entrySet()) {
                        if (e.getKey().equalsIgnoreCase(target.geomColumn())) {
                            continue;
                        }
                        if ("OBJECTID".equalsIgnoreCase(e.getKey()) && e.getValue() != null) {
                            fid = String.valueOf(e.getValue());
                        }
                        attrs.put(e.getKey(), e.getValue());
                    }
                    return new GisRecord(target.tableName(), fid, rowNumber, geom, attrs, target.crs());
                }

                @Override
                public void close() {
                    if (!closed) {
                        closed = true;
                        closeQuietly(finalDb);
                    }
                }
            };
        } catch (GisDriverException e) {
            throw e;
        } catch (Exception e) {
            throw new GisDriverException("打开 Personal GDB (.mdb) 图层失败: " + resolvedPath + " -> " + e.getMessage(), e);
        } finally {
            if (!handedOff) {
                closeQuietly(db);
            }
        }
    }

    private static Database openReadOnly(Path resolvedPath) throws IOException {
        return new DatabaseBuilder(resolvedPath.toFile()).setReadOnly(true).open();
    }

    private Map<Integer, CrsInfo> readSpatialRefs(Database db) throws IOException {
        Map<Integer, CrsInfo> map = new HashMap<>();
        Table srsTable = findTableIgnoreCase(db, "GDB_SpatialRefs");
        if (srsTable == null) {
            return map;
        }
        for (Row row : srsTable) {
            Object sridObj = getIgnoreCase(row, "SRID");
            if (!(sridObj instanceof Number n)) {
                continue;
            }
            int key = n.intValue();
            Object srTextObj = getIgnoreCase(row, "SRTEXT");
            Object authSridObj = getIgnoreCase(row, "AUTH_SRID");
            String wkt = srTextObj != null ? String.valueOf(srTextObj).trim() : null;
            CrsInfo info = (wkt != null && !wkt.isBlank()) ? crsParser.parseWkt(wkt) : CrsInfo.unknown();
            if (info.srid() == null && authSridObj instanceof Number authN && authN.intValue() > 0) {
                info = new CrsInfo(authN.intValue(), "EPSG", info.name() != null ? info.name() : "EPSG:" + authN.intValue(), wkt);
            }
            map.put(key, info);
        }
        return map;
    }

    private List<MdbLayerDescriptor> discoverSpatialLayers(Database db, Map<Integer, CrsInfo> spatialRefs) throws IOException {
        List<MdbLayerDescriptor> result = new ArrayList<>();
        Table geomColsTable = findTableIgnoreCase(db, "GDB_GeomColumns");
        if (geomColsTable != null) {
            for (Row row : geomColsTable) {
                String tableName = asString(getIgnoreCase(row, "TableName"));
                String fieldName = asString(getIgnoreCase(row, "FieldName"));
                if (tableName == null || tableName.isBlank() || isSystemTable(tableName)) {
                    continue;
                }
                if (findTableIgnoreCase(db, tableName) == null) {
                    continue;
                }
                int shapeType = asInt(getIgnoreCase(row, "ShapeType"), 0);
                Integer sridKey = asInteger(getIgnoreCase(row, "SRID"));
                CrsInfo crs = (sridKey != null && spatialRefs.containsKey(sridKey))
                        ? spatialRefs.get(sridKey)
                        : CrsInfo.unknown();
                BoundingBox extent = readExtent(row, crs.srid());
                result.add(new MdbLayerDescriptor(
                        tableName,
                        fieldName != null && !fieldName.isBlank() ? fieldName : "Shape",
                        mapGdbShapeTypeName(shapeType),
                        extent,
                        crs
                ));
            }
        }

        // 兜底探测：若不存在 GDB_GeomColumns 或为空，则扫描含二进制 Shape 列的用户表
        if (result.isEmpty()) {
            for (String tableName : db.getTableNames()) {
                if (isSystemTable(tableName)) {
                    continue;
                }
                Table table = db.getTable(tableName);
                for (Column col : table.getColumns()) {
                    if ((col.getType() == DataType.OLE || col.getType() == DataType.BINARY)
                            && (col.getName().equalsIgnoreCase("Shape") || col.getName().equalsIgnoreCase("geom"))) {
                        result.add(new MdbLayerDescriptor(tableName, col.getName(), "Geometry", null, CrsInfo.unknown()));
                        break;
                    }
                }
            }
        }
        return result;
    }

    private BoundingBox readExtent(Row row, Integer srid) {
        Double minX = asDouble(getIgnoreCase(row, "ExtentLeft"));
        Double minY = asDouble(getIgnoreCase(row, "ExtentBottom"));
        Double maxX = asDouble(getIgnoreCase(row, "ExtentRight"));
        Double maxY = asDouble(getIgnoreCase(row, "ExtentTop"));
        if (minX != null && minY != null && maxX != null && maxY != null) {
            return new BoundingBox(minX, minY, maxX, maxY, srid);
        }
        return null;
    }

    private MdbLayerDescriptor selectLayer(List<MdbLayerDescriptor> layers, String requested) {
        if (requested == null || requested.isBlank()) {
            return layers.get(0);
        }
        for (MdbLayerDescriptor l : layers) {
            if (l.tableName().equalsIgnoreCase(requested)) {
                return l;
            }
        }
        throw new GisDriverException("Personal GDB (.mdb) 中未找到指定图层: " + requested);
    }

    private static boolean isSystemTable(String tableName) {
        String upper = tableName.toUpperCase(Locale.ROOT);
        return upper.startsWith("GDB_") || upper.startsWith("MSYS");
    }

    private static Table findTableIgnoreCase(Database db, String name) throws IOException {
        for (String t : db.getTableNames()) {
            if (t.equalsIgnoreCase(name)) {
                return db.getTable(t);
            }
        }
        return null;
    }

    private static Object getIgnoreCase(Row row, String colName) {
        if (row.containsKey(colName)) {
            return row.get(colName);
        }
        for (Map.Entry<String, Object> e : row.entrySet()) {
            if (e.getKey().equalsIgnoreCase(colName)) {
                return e.getValue();
            }
        }
        return null;
    }

    private static String mapGdbShapeTypeName(int code) {
        return switch (code) {
            case 1 -> "Point";
            case 2 -> "MultiPoint";
            case 3 -> "LineString";
            case 4 -> "Polygon";
            default -> "Geometry";
        };
    }

    private static Class<?> mapAccessTypeToJava(DataType type) {
        return switch (type) {
            case BYTE, INT -> Short.class;
            case LONG -> Integer.class;
            case FLOAT -> Float.class;
            case DOUBLE, MONEY, NUMERIC -> Double.class;
            case BOOLEAN -> Boolean.class;
            case SHORT_DATE_TIME -> Date.class;
            case BINARY, OLE -> byte[].class;
            default -> String.class;
        };
    }

    private static String asString(Object v) {
        return v == null ? null : String.valueOf(v);
    }

    private static Integer asInteger(Object v) {
        return v instanceof Number n ? n.intValue() : null;
    }

    private static int asInt(Object v, int def) {
        return v instanceof Number n ? n.intValue() : def;
    }

    private static Double asDouble(Object v) {
        return v instanceof Number n ? n.doubleValue() : null;
    }

    private static void closeQuietly(Database db) {
        if (db != null) {
            try {
                db.close();
            } catch (IOException ignored) {
            }
        }
    }

    private record MdbLayerDescriptor(
            String tableName,
            String geomColumn,
            String geometryType,
            BoundingBox extent,
            CrsInfo crs
    ) {
    }
}
