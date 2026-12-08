package com.yonsion.easygis.driver.shapefile;

import com.yonsion.easygis.crs.GeoToolsCrsTransformer;
import com.yonsion.easygis.driver.GisDataWriter;
import com.yonsion.easygis.driver.GisWriteSession;
import com.yonsion.easygis.driver.LayerWriteSchema;
import com.yonsion.easygis.driver.WriteSessionOptions;
import com.yonsion.easygis.exception.GisDriverException;
import com.yonsion.easygis.io.GisOutputTarget;
import com.yonsion.easygis.io.ZipUtils;
import com.yonsion.easygis.model.GisFormat;
import com.yonsion.easygis.model.GisRecord;
import com.yonsion.easygis.model.ShpFieldNameStrategy;
import org.geotools.api.data.FeatureWriter;
import org.geotools.api.data.Transaction;
import org.geotools.api.feature.simple.SimpleFeature;
import org.geotools.api.feature.simple.SimpleFeatureType;
import org.geotools.api.referencing.crs.CoordinateReferenceSystem;
import org.geotools.data.shapefile.ShapefileDataStore;
import org.geotools.data.shapefile.ShapefileDataStoreFactory;
import org.geotools.feature.simple.SimpleFeatureTypeBuilder;
import org.geotools.referencing.CRS;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.MultiLineString;
import org.locationtech.jts.geom.MultiPoint;
import org.locationtech.jts.geom.MultiPolygon;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.Polygon;

import java.io.IOException;
import java.io.Serializable;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * 纯 Java Shapefile 写出驱动（基于 GeoTools）：
 * <ul>
 *     <li>自动执行 DBF 10 字节字段名治理，并记录原始字段名到 DBF 短字段名的完整映射表</li>
 *     <li>自动生成 .shp / .dbf / .shx / .prj / .cpg 配套文件</li>
 *     <li>支持多图层写入同一目标目录或自动打包到同一个 .zip（Path 或 OutputStream）</li>
 * </ul>
 */
public class ShapefileDataWriter implements GisDataWriter {

    @Override
    public boolean supports(GisFormat format) {
        return format == GisFormat.SHAPEFILE;
    }

    @Override
    public GisWriteSession openSession(Path workDir, WriteSessionOptions options) {
        return new ShapefileWriteSession(workDir, options);
    }

    private static final class ShapefileWriteSession implements GisWriteSession {

        private final Path stageDir;
        private final WriteSessionOptions options;
        private final Map<String, Map<String, String>> layerFieldMappings = new LinkedHashMap<>();
        private final List<String> writtenLayers = new ArrayList<>();

        ShapefileWriteSession(Path workDir, WriteSessionOptions options) {
            this.stageDir = workDir.resolve("shp-stage");
            this.options = options;
            try {
                Files.createDirectories(stageDir);
            } catch (IOException e) {
                throw new GisDriverException("创建 Shapefile 暂存目录失败: " + stageDir, e);
            }
        }

        @Override
        public long writeLayer(LayerWriteSchema schema, Iterator<GisRecord> records) {
            String layerName = sanitizeFileName(schema.layerName() != null && !schema.layerName().isBlank()
                    ? schema.layerName() : "layer_" + (writtenLayers.size() + 1));
            Charset charset = schema.charset() != null
                    ? schema.charset()
                    : (options.driverOptions() != null ? options.driverOptions().getCharset() : StandardCharsets.UTF_8);
            ShpFieldNameStrategy strategy = options.driverOptions() != null
                    ? options.driverOptions().getShpFieldNameStrategy()
                    : ShpFieldNameStrategy.AUTO_TRUNCATE_DEDUP;

            // 先读取首条记录用于精确推断动态 Map 模式下的字段与几何类型
            GisRecord firstRecord = records.hasNext() ? records.next() : null;
            List<LayerWriteSchema.FieldDef> effectiveFields = resolveEffectiveFields(schema, firstRecord);
            Class<? extends Geometry> effectiveGeomType = resolveGeometryClass(schema.geometryType(), firstRecord);

            List<String> originalNames = effectiveFields.stream().map(LayerWriteSchema.FieldDef::name).toList();
            Map<String, String> fieldMap = ShpFieldNameTruncator.resolveFieldNames(originalNames, charset, strategy);
            layerFieldMappings.put(schema.layerName() != null ? schema.layerName() : layerName, Collections.unmodifiableMap(fieldMap));

            Path shpPath = stageDir.resolve(layerName + ".shp");
            ShapefileDataStore store = null;
            long count = 0L;
            try {
                CoordinateReferenceSystem crs = resolveGeoToolsCrs(schema);
                SimpleFeatureTypeBuilder tb = new SimpleFeatureTypeBuilder();
                tb.setName(layerName);
                if (crs != null) {
                    tb.setCRS(crs);
                }
                tb.add("the_geom", effectiveGeomType);
                for (LayerWriteSchema.FieldDef f : effectiveFields) {
                    String dbfName = fieldMap.get(f.name());
                    Class<?> dbfType = normalizeDbfType(f.javaType());
                    if (dbfType == String.class && f.length() != null && f.length() > 0) {
                        tb.length(Math.min(f.length(), 254));
                    }
                    tb.add(dbfName, dbfType);
                }
                SimpleFeatureType featureType = tb.buildFeatureType();

                Map<String, Serializable> params = new HashMap<>();
                params.put("url", shpPath.toUri().toURL());
                params.put("create spatial index", Boolean.TRUE);
                ShapefileDataStoreFactory factory = new ShapefileDataStoreFactory();
                store = (ShapefileDataStore) factory.createNewDataStore(params);
                store.setCharset(charset);
                store.createSchema(featureType);
                if (crs != null) {
                    store.forceSchemaCRS(crs);
                }

                try (FeatureWriter<SimpleFeatureType, SimpleFeature> writer =
                             store.getFeatureWriterAppend(store.getTypeNames()[0], Transaction.AUTO_COMMIT)) {
                    if (firstRecord != null) {
                        writeOneFeature(writer, firstRecord, effectiveFields, fieldMap, effectiveGeomType);
                        count++;
                    }
                    while (records.hasNext()) {
                        GisRecord rec = records.next();
                        writeOneFeature(writer, rec, effectiveFields, fieldMap, effectiveGeomType);
                        count++;
                    }
                }

                // 显式写出 .cpg 编码文件确保跨平台（QGIS/ArcGIS/GeoTools）中文不乱码
                Path cpgPath = stageDir.resolve(layerName + ".cpg");
                Files.writeString(cpgPath, charset.name(), StandardCharsets.US_ASCII);
                writtenLayers.add(layerName);
                return count;
            } catch (GisDriverException e) {
                throw e;
            } catch (Exception e) {
                throw new GisDriverException("写出 Shapefile 图层 '" + layerName + "' 失败: " + e.getMessage(), e);
            } finally {
                if (store != null) {
                    store.dispose();
                }
            }
        }

        @Override
        public Path finish(GisOutputTarget target) {
            try {
                if (target.isStream()) {
                    ZipUtils.zipDirectory(stageDir, target.outputStream().orElseThrow());
                    return null;
                }
                Path outPath = target.path().orElseThrow();
                if (target.isZipPath()) {
                    ZipUtils.zipDirectory(stageDir, outPath);
                    return outPath;
                }
                String lowerName = outPath.getFileName() != null
                        ? outPath.getFileName().toString().toLowerCase(Locale.ROOT) : "";
                if (lowerName.endsWith(".shp")) {
                    // 单图层直接落盘到指定 .shp 同级目录（多图层则额外保留其余图层于同目录）
                    Path parent = outPath.getParent();
                    if (parent != null) {
                        Files.createDirectories(parent);
                    }
                    if (writtenLayers.size() == 1) {
                        String stageBase = writtenLayers.get(0);
                        String targetBase = outPath.getFileName().toString();
                        targetBase = targetBase.substring(0, targetBase.length() - 4);
                        try (Stream<Path> files = Files.list(stageDir)) {
                            for (Path file : files.toList()) {
                                String fn = file.getFileName().toString();
                                String ext = fn.substring(stageBase.length());
                                Files.copy(file, parent.resolve(targetBase + ext), StandardCopyOption.REPLACE_EXISTING);
                            }
                        }
                    } else {
                        copyAllFiles(stageDir, parent);
                    }
                    return outPath;
                }
                // 目标为目录：拷贝全部 Shapefile 图层组到该目录
                Files.createDirectories(outPath);
                copyAllFiles(stageDir, outPath);
                return outPath;
            } catch (IOException e) {
                throw new GisDriverException("封装输出 Shapefile 产物失败: " + e.getMessage(), e);
            }
        }

        @Override
        public Map<String, Map<String, String>> fieldNameMapping() {
            return Collections.unmodifiableMap(layerFieldMappings);
        }

        @Override
        public void close() {
            // 暂存目录由外层 TempWorkspace 统一清理
        }

        private void writeOneFeature(FeatureWriter<SimpleFeatureType, SimpleFeature> writer,
                                     GisRecord rec,
                                     List<LayerWriteSchema.FieldDef> fields,
                                     Map<String, String> fieldMap,
                                     Class<? extends Geometry> geomType) throws IOException {
            SimpleFeature feature = writer.next();
            Geometry geom = adaptGeometryForShapefile(rec.getGeometry(), geomType);
            feature.setDefaultGeometry(geom);
            for (LayerWriteSchema.FieldDef f : fields) {
                String dbfName = fieldMap.get(f.name());
                Object val = rec.getAttributes().get(f.name());
                feature.setAttribute(dbfName, normalizeDbfValue(val, normalizeDbfType(f.javaType())));
            }
            writer.write();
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

        private Class<? extends Geometry> resolveGeometryClass(Class<? extends Geometry> declared, GisRecord firstRecord) {
            Class<? extends Geometry> base = declared;
            if (base == null || base == Geometry.class) {
                if (firstRecord != null && firstRecord.getGeometry() != null) {
                    base = firstRecord.getGeometry().getClass();
                } else {
                    return MultiPolygon.class;
                }
            }
            // Shapefile 规范中 Polygon/LineString 推荐采用 MultiPolygon/MultiLineString 以兼容单多部件混排
            if (base == Polygon.class) {
                return MultiPolygon.class;
            }
            if (base == LineString.class) {
                return MultiLineString.class;
            }
            return base;
        }

        private Geometry adaptGeometryForShapefile(Geometry geom, Class<? extends Geometry> targetType) {
            if (geom == null) {
                return null;
            }
            if (targetType == MultiPolygon.class && geom instanceof Polygon p) {
                return p.getFactory().createMultiPolygon(new Polygon[]{p});
            }
            if (targetType == MultiLineString.class && geom instanceof LineString ls) {
                return ls.getFactory().createMultiLineString(new LineString[]{ls});
            }
            if (targetType == MultiPoint.class && geom instanceof Point pt) {
                return pt.getFactory().createMultiPoint(new Point[]{pt});
            }
            return geom;
        }

        private CoordinateReferenceSystem resolveGeoToolsCrs(LayerWriteSchema schema) throws Exception {
            if (schema.srid() != null && schema.srid() > 0) {
                if (options.crsTransformer() instanceof GeoToolsCrsTransformer gt) {
                    return gt.decodeSrid(schema.srid());
                }
                return CRS.decode("EPSG:" + schema.srid(), true);
            }
            if (schema.crsWkt() != null && !schema.crsWkt().isBlank()) {
                return CRS.parseWKT(schema.crsWkt());
            }
            return null;
        }

        private Class<?> normalizeDbfType(Class<?> javaType) {
            if (javaType == null) {
                return String.class;
            }
            if (javaType == Integer.class || javaType == int.class
                    || javaType == Short.class || javaType == short.class
                    || javaType == Byte.class || javaType == byte.class) {
                return Integer.class;
            }
            if (javaType == Long.class || javaType == long.class) {
                return Long.class;
            }
            if (javaType == Double.class || javaType == double.class
                    || javaType == Float.class || javaType == float.class
                    || Number.class.isAssignableFrom(javaType)) {
                return Double.class;
            }
            if (javaType == Boolean.class || javaType == boolean.class) {
                return Boolean.class;
            }
            if (javaType == Date.class) {
                return Date.class;
            }
            return String.class;
        }

        private Object normalizeDbfValue(Object val, Class<?> dbfType) {
            if (val == null) {
                return null;
            }
            if (dbfType == String.class) {
                return String.valueOf(val);
            }
            if (dbfType == Integer.class && val instanceof Number n) {
                return n.intValue();
            }
            if (dbfType == Long.class && val instanceof Number n) {
                return n.longValue();
            }
            if (dbfType == Double.class && val instanceof Number n) {
                return n.doubleValue();
            }
            return val;
        }

        private void copyAllFiles(Path fromDir, Path toDir) throws IOException {
            try (Stream<Path> files = Files.list(fromDir)) {
                for (Path file : files.toList()) {
                    if (Files.isRegularFile(file)) {
                        Files.copy(file, toDir.resolve(file.getFileName()), StandardCopyOption.REPLACE_EXISTING);
                    }
                }
            }
        }

        private String sanitizeFileName(String name) {
            return name.replaceAll("[\\\\/:*?\"<>|]", "_");
        }
    }
}
