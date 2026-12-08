package com.yonsion.easygis.driver.mdb;

import com.healthmarketscience.jackcess.ColumnBuilder;
import com.healthmarketscience.jackcess.DataType;
import com.healthmarketscience.jackcess.Database;
import com.healthmarketscience.jackcess.DatabaseBuilder;
import com.healthmarketscience.jackcess.Table;
import com.healthmarketscience.jackcess.TableBuilder;
import com.yonsion.easygis.driver.GisDataWriter;
import com.yonsion.easygis.driver.GisWriteSession;
import com.yonsion.easygis.driver.LayerWriteSchema;
import com.yonsion.easygis.driver.WriteSessionOptions;
import com.yonsion.easygis.exception.GisDriverException;
import com.yonsion.easygis.io.GisOutputTarget;
import com.yonsion.easygis.io.ZipUtils;
import com.yonsion.easygis.model.GisFormat;
import com.yonsion.easygis.model.GisRecord;
import org.locationtech.jts.geom.Envelope;
import org.locationtech.jts.geom.Geometry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 【实验性/可选】纯 Java Personal GDB（.mdb）写出驱动（基于 Jackcess + {@link EsriShapeBlobCodec}）。
 * <p>
 * <b>兼容边界说明</b>：程序化创建 Jet 4.0 .mdb 并写入 {@code GDB_ReleaseInfo} / {@code GDB_SpatialRefs} /
 * {@code GDB_GeomColumns} / {@code GDB_ObjectClasses} 与要素表（ESRI Shape BLOB），
 * 适用于常规 GIS 工具、GDAL/QGIS 及本框架读取；若需 ArcMap 10.x 复杂拓扑、属性域或空间索引，
 * 请通过自定义更高优先级的 {@link GisDataWriter} SPI 桥接 ArcPy / FME。
 */
public class ExperimentalJackcessMdbDataWriter implements GisDataWriter {

    private static final Logger log = LoggerFactory.getLogger(ExperimentalJackcessMdbDataWriter.class);

    @Override
    public boolean supports(GisFormat format) {
        return format == GisFormat.PERSONAL_GDB;
    }

    @Override
    public GisWriteSession openSession(Path workDir, WriteSessionOptions options) {
        if (options.driverOptions() != null && !options.driverOptions().isMdbExperimentalWriteEnabled()) {
            throw new GisDriverException(
                    "实验性 Personal GDB (.mdb) 写出功能已关闭，如需开启请设置 easy-gis.write.mdb-experimental-write-enabled=true，或注册自定义 GisDataWriter SPI");
        }
        log.warn("正在使用实验性纯 Java MDB 写出驱动（兼容常规 GIS/GDAL/QGIS 及本框架回读；ArcMap 复杂特性建议通过 SPI 桥接 ArcPy/FME）");
        return new MdbWriteSession(workDir, options);
    }

    private static final class MdbWriteSession implements GisWriteSession {

        private final Path stageMdb;
        private final WriteSessionOptions options;
        private Database database;
        private int nextObjectClassId = 1;
        private int nextSridKey = 1;
        private final Map<String, Integer> sridKeyCache = new LinkedHashMap<>();

        MdbWriteSession(Path workDir, WriteSessionOptions options) {
            this.stageMdb = workDir.resolve("export.mdb");
            this.options = options;
            initDatabase();
        }

        private void initDatabase() {
            try {
                this.database = DatabaseBuilder.create(Database.FileFormat.V2000, stageMdb.toFile());

                // 初始化 ArcGIS Personal GDB 基础系统元数据表
                Table releaseInfo = new TableBuilder("GDB_ReleaseInfo")
                        .addColumn(new ColumnBuilder("Major", DataType.LONG))
                        .addColumn(new ColumnBuilder("Minor", DataType.LONG))
                        .addColumn(new ColumnBuilder("Bugfix", DataType.LONG))
                        .toTable(database);
                releaseInfo.addRow(2, 2, 0);

                new TableBuilder("GDB_SpatialRefs")
                        .addColumn(new ColumnBuilder("SRID", DataType.LONG))
                        .addColumn(new ColumnBuilder("SRTEXT", DataType.MEMO))
                        .addColumn(new ColumnBuilder("AUTH_SRID", DataType.LONG))
                        .addColumn(new ColumnBuilder("FalseX", DataType.DOUBLE))
                        .addColumn(new ColumnBuilder("FalseY", DataType.DOUBLE))
                        .addColumn(new ColumnBuilder("XYUnits", DataType.DOUBLE))
                        .toTable(database);

                new TableBuilder("GDB_GeomColumns")
                        .addColumn(new ColumnBuilder("TableName", DataType.TEXT))
                        .addColumn(new ColumnBuilder("FieldName", DataType.TEXT))
                        .addColumn(new ColumnBuilder("ShapeType", DataType.LONG))
                        .addColumn(new ColumnBuilder("ExtentLeft", DataType.DOUBLE))
                        .addColumn(new ColumnBuilder("ExtentBottom", DataType.DOUBLE))
                        .addColumn(new ColumnBuilder("ExtentRight", DataType.DOUBLE))
                        .addColumn(new ColumnBuilder("ExtentTop", DataType.DOUBLE))
                        .addColumn(new ColumnBuilder("SRID", DataType.LONG))
                        .toTable(database);

                new TableBuilder("GDB_ObjectClasses")
                        .addColumn(new ColumnBuilder("ID", DataType.LONG))
                        .addColumn(new ColumnBuilder("Name", DataType.TEXT))
                        .addColumn(new ColumnBuilder("CLSID", DataType.TEXT))
                        .toTable(database);
            } catch (IOException e) {
                close();
                throw new GisDriverException("初始化 Personal GDB (.mdb) 模板结构失败: " + e.getMessage(), e);
            } catch (Throwable t) {
                close();
                throw t;
            }
        }

        @Override
        public long writeLayer(LayerWriteSchema schema, Iterator<GisRecord> records) {
            String layerName = (schema.layerName() != null && !schema.layerName().isBlank())
                    ? schema.layerName().replaceAll("[^A-Za-z0-9_\\u4e00-\\u9fa5]", "_")
                    : "layer_" + nextObjectClassId;

            GisRecord firstRecord = records.hasNext() ? records.next() : null;
            List<LayerWriteSchema.FieldDef> effectiveFields = resolveEffectiveFields(schema, firstRecord);
            Class<? extends Geometry> geomType = resolveGeomType(schema.geometryType(), firstRecord);

            try {
                int sridKey = registerSpatialRef(schema);
                TableBuilder tb = new TableBuilder(layerName)
                        .addColumn(new ColumnBuilder("OBJECTID", DataType.LONG))
                        .addColumn(new ColumnBuilder("Shape", DataType.OLE));

                for (LayerWriteSchema.FieldDef f : effectiveFields) {
                    if ("OBJECTID".equalsIgnoreCase(f.name()) || "Shape".equalsIgnoreCase(f.name())) {
                        continue;
                    }
                    DataType dt = mapJavaTypeToAccess(f.javaType());
                    ColumnBuilder cb = new ColumnBuilder(f.name(), dt);
                    if (dt == DataType.TEXT) {
                        int len = (f.length() != null && f.length() > 0) ? Math.min(f.length(), 255) : 255;
                        cb.setLengthInUnits(len);
                    }
                    tb.addColumn(cb);
                }
                Table layerTable = tb.toTable(database);

                Envelope extent = new Envelope();
                long count = 0L;
                if (firstRecord != null) {
                    count++;
                    writeRow(layerTable, count, firstRecord, effectiveFields, extent);
                }
                while (records.hasNext()) {
                    count++;
                    writeRow(layerTable, count, records.next(), effectiveFields, extent);
                }

                // 回填 GDB_ObjectClasses 与 GDB_GeomColumns 元数据
                Table objClasses = database.getTable("GDB_ObjectClasses");
                objClasses.addRow(nextObjectClassId++, layerName, "{52353152-891A-11D0-BEC6-00805F7C4268}");

                Table geomCols = database.getTable("GDB_GeomColumns");
                geomCols.addRow(
                        layerName,
                        "Shape",
                        EsriShapeBlobCodec.toGdbGeomColumnShapeType(geomType),
                        extent.isNull() ? 0.0 : extent.getMinX(),
                        extent.isNull() ? 0.0 : extent.getMinY(),
                        extent.isNull() ? 0.0 : extent.getMaxX(),
                        extent.isNull() ? 0.0 : extent.getMaxY(),
                        sridKey
                );
                return count;
            } catch (Exception e) {
                throw new GisDriverException("写出 Personal GDB (.mdb) 图层 '" + layerName + "' 失败: " + e.getMessage(), e);
            }
        }

        @Override
        public Path finish(GisOutputTarget target) {
            close();
            try {
                if (target.isStream()) {
                    Files.copy(stageMdb, target.outputStream().orElseThrow());
                    return null;
                }
                Path outPath = target.path().orElseThrow();
                if (target.isZipPath()) {
                    Path zipDir = stageMdb.getParent().resolve("mdb-zip");
                    Files.createDirectories(zipDir);
                    Files.copy(stageMdb, zipDir.resolve("export.mdb"), StandardCopyOption.REPLACE_EXISTING);
                    ZipUtils.zipDirectory(zipDir, outPath);
                    return outPath;
                }
                if (outPath.getParent() != null) {
                    Files.createDirectories(outPath.getParent());
                }
                Files.copy(stageMdb, outPath, StandardCopyOption.REPLACE_EXISTING);
                return outPath;
            } catch (IOException e) {
                throw new GisDriverException("输出 Personal GDB (.mdb) 产物失败: " + e.getMessage(), e);
            }
        }

        @Override
        public void close() {
            Database db = this.database;
            if (db != null) {
                this.database = null;
                try {
                    db.flush();
                } catch (IOException ignored) {
                } finally {
                    try {
                        db.close();
                    } catch (IOException ignored) {
                    }
                }
            }
        }

        private void writeRow(Table table,
                              long objectId,
                              GisRecord rec,
                              List<LayerWriteSchema.FieldDef> fields,
                              Envelope extent) throws IOException {
            Geometry geom = rec.getGeometry();
            byte[] blob = EsriShapeBlobCodec.encode(geom);
            if (geom != null && !geom.isEmpty()) {
                extent.expandToInclude(geom.getEnvelopeInternal());
            }

            List<Object> values = new ArrayList<>(fields.size() + 2);
            values.add((int) objectId);
            values.add(blob);
            for (LayerWriteSchema.FieldDef f : fields) {
                if ("OBJECTID".equalsIgnoreCase(f.name()) || "Shape".equalsIgnoreCase(f.name())) {
                    continue;
                }
                Object val = rec.getAttributes().get(f.name());
                values.add(normalizeAccessValue(val, mapJavaTypeToAccess(f.javaType())));
            }
            table.addRow(values.toArray());
        }

        private int registerSpatialRef(LayerWriteSchema schema) throws IOException {
            Integer srid = schema.srid();
            String wkt = schema.crsWkt();
            if ((wkt == null || wkt.isBlank()) && srid != null && srid > 0 && options.crsTransformer() != null) {
                wkt = options.crsTransformer().toWkt(srid);
            }
            String cacheKey = (srid != null ? srid : 0) + ":" + (wkt != null ? wkt : "");
            if (sridKeyCache.containsKey(cacheKey)) {
                return sridKeyCache.get(cacheKey);
            }
            int key = nextSridKey++;
            Table srsTable = database.getTable("GDB_SpatialRefs");
            srsTable.addRow(key, wkt != null ? wkt : "", srid != null ? srid : 0, -400.0, -400.0, 1_000_000_000.0);
            sridKeyCache.put(cacheKey, key);
            return key;
        }

        private List<LayerWriteSchema.FieldDef> resolveEffectiveFields(LayerWriteSchema schema, GisRecord firstRecord) {
            if (!schema.fields().isEmpty()) {
                return schema.fields();
            }
            List<LayerWriteSchema.FieldDef> inferred = new ArrayList<>();
            if (firstRecord != null) {
                for (Map.Entry<String, Object> e : firstRecord.getAttributes().entrySet()) {
                    Class<?> type = e.getValue() != null ? e.getValue().getClass() : String.class;
                    inferred.add(new LayerWriteSchema.FieldDef(e.getKey(), type, null, null, true));
                }
            }
            return inferred;
        }

        private Class<? extends Geometry> resolveGeomType(Class<? extends Geometry> declared, GisRecord firstRecord) {
            if (declared != null && declared != Geometry.class) {
                return declared;
            }
            if (firstRecord != null && firstRecord.getGeometry() != null) {
                return firstRecord.getGeometry().getClass();
            }
            return Geometry.class;
        }

        private DataType mapJavaTypeToAccess(Class<?> javaType) {
            if (javaType == null) {
                return DataType.TEXT;
            }
            if (javaType == Integer.class || javaType == int.class
                    || javaType == Short.class || javaType == short.class
                    || javaType == Byte.class || javaType == byte.class) {
                return DataType.LONG;
            }
            if (javaType == Long.class || javaType == long.class
                    || javaType == Double.class || javaType == double.class
                    || javaType == Float.class || javaType == float.class
                    || Number.class.isAssignableFrom(javaType)) {
                return DataType.DOUBLE;
            }
            if (javaType == Boolean.class || javaType == boolean.class) {
                return DataType.BOOLEAN;
            }
            if (javaType == Date.class) {
                return DataType.SHORT_DATE_TIME;
            }
            return DataType.TEXT;
        }

        private Object normalizeAccessValue(Object val, DataType dt) {
            if (val == null) {
                return null;
            }
            return switch (dt) {
                case LONG -> val instanceof Number n ? n.intValue() : Integer.parseInt(String.valueOf(val));
                case DOUBLE -> val instanceof Number n ? n.doubleValue() : Double.parseDouble(String.valueOf(val));
                case BOOLEAN -> val instanceof Boolean b ? b : Boolean.parseBoolean(String.valueOf(val));
                case SHORT_DATE_TIME -> val instanceof Date d ? d : null;
                default -> String.valueOf(val);
            };
        }
    }
}
