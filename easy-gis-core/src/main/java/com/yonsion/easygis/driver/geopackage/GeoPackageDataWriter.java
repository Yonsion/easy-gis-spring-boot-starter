package com.yonsion.easygis.driver.geopackage;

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
import org.geotools.api.data.SimpleFeatureWriter;
import org.geotools.api.data.Transaction;
import org.geotools.api.feature.simple.SimpleFeature;
import org.geotools.api.feature.simple.SimpleFeatureType;
import org.geotools.api.referencing.crs.CoordinateReferenceSystem;
import org.geotools.data.DefaultTransaction;
import org.geotools.feature.simple.SimpleFeatureTypeBuilder;
import org.geotools.filter.identity.FeatureIdImpl;
import org.geotools.geometry.jts.ReferencedEnvelope;
import org.geotools.geopkg.FeatureEntry;
import org.geotools.geopkg.GeoPackage;
import org.geotools.referencing.CRS;
import org.geotools.util.factory.Hints;
import org.locationtech.jts.geom.Envelope;
import org.locationtech.jts.geom.Geometry;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * 纯 Java GeoPackage（.gpkg）写出驱动（基于 GeoTools gt-geopkg），支持在同一单文件中连续写入多个图层并建立空间索引。
 */
public class GeoPackageDataWriter implements GisDataWriter {

    @Override
    public boolean supports(GisFormat format) {
        return format == GisFormat.GEO_PACKAGE;
    }

    @Override
    public GisWriteSession openSession(Path workDir, WriteSessionOptions options) {
        return new GeoPackageWriteSession(workDir, options);
    }

    private static final class GeoPackageWriteSession implements GisWriteSession {

        private final Path stageGpkg;
        private final WriteSessionOptions options;
        private boolean initialized = false;
        private int layerIndex = 0;

        GeoPackageWriteSession(Path workDir, WriteSessionOptions options) {
            this.stageGpkg = workDir.resolve("output.gpkg");
            this.options = options;
        }

        @Override
        public long writeLayer(LayerWriteSchema schema, Iterator<GisRecord> records) {
            layerIndex++;
            String layerName = (schema.layerName() != null && !schema.layerName().isBlank())
                    ? schema.layerName() : "layer_" + layerIndex;
            String geomCol = (schema.geometryColumn() != null && !schema.geometryColumn().isBlank())
                    ? schema.geometryColumn() : "geom";

            GisRecord firstRecord = records.hasNext() ? records.next() : null;
            List<LayerWriteSchema.FieldDef> effectiveFields = resolveEffectiveFields(schema, firstRecord);
            Class<? extends Geometry> geomType = resolveGeomType(schema.geometryType(), firstRecord);

            long count = 0L;
            try (GeoPackage geopkg = new GeoPackage(stageGpkg.toFile())) {
                if (!initialized) {
                    geopkg.init();
                    initialized = true;
                }
                int effectiveSrid = (schema.srid() != null && schema.srid() > 0) ? schema.srid() : 4326;
                CoordinateReferenceSystem crs = resolveGeoToolsCrs(schema, effectiveSrid);
                try {
                    geopkg.addCRS(effectiveSrid);
                } catch (Exception ignored) {
                    // 部分默认内置 SRID（如 4326）已存在，忽略重复注册异常
                }

                SimpleFeatureTypeBuilder tb = new SimpleFeatureTypeBuilder();
                tb.setName(layerName);
                if (crs != null) {
                    tb.setCRS(crs);
                }
                tb.add(geomCol, geomType);
                for (LayerWriteSchema.FieldDef f : effectiveFields) {
                    tb.add(f.name(), normalizeType(f.javaType()));
                }
                SimpleFeatureType featureType = tb.buildFeatureType();

                FeatureEntry entry = new FeatureEntry();
                entry.setTableName(layerName);
                entry.setGeometryColumn(geomCol);
                entry.setSrid(effectiveSrid);
                Envelope initEnv = (firstRecord != null && firstRecord.getGeometry() != null && !firstRecord.getGeometry().isEmpty())
                        ? firstRecord.getGeometry().getEnvelopeInternal()
                        : new Envelope(0, 0, 0, 0);
                entry.setBounds(new ReferencedEnvelope(initEnv, crs));
                geopkg.create(entry, featureType);

                Envelope actualBounds = new Envelope();
                try (Transaction tx = new DefaultTransaction("gpkg-write-" + layerName)) {
                    try (SimpleFeatureWriter writer = geopkg.writer(entry, true, null, tx)) {
                        if (firstRecord != null) {
                            count++;
                            writeFeature(writer, layerName, firstRecord, count, effectiveFields, actualBounds);
                        }
                        while (records.hasNext()) {
                            count++;
                            writeFeature(writer, layerName, records.next(), count, effectiveFields, actualBounds);
                        }
                    }
                    tx.commit();
                }

                // 精确更新 gpkg_contents 中的图层实际外包框
                if (!actualBounds.isNull()) {
                    try (Connection conn = geopkg.getDataSource().getConnection();
                         PreparedStatement ps = conn.prepareStatement(
                                 "UPDATE gpkg_contents SET min_x = ?, min_y = ?, max_x = ?, max_y = ? WHERE table_name = ?")) {
                        ps.setDouble(1, actualBounds.getMinX());
                        ps.setDouble(2, actualBounds.getMinY());
                        ps.setDouble(3, actualBounds.getMaxX());
                        ps.setDouble(4, actualBounds.getMaxY());
                        ps.setString(5, layerName);
                        ps.executeUpdate();
                    }
                }

                // 创建 R-Tree 空间索引提升后续空间查询效率
                if (count > 0) {
                    geopkg.createSpatialIndex(entry);
                }
                return count;
            } catch (Exception e) {
                throw new GisDriverException("写出 GeoPackage 图层 '" + layerName + "' 失败: " + e.getMessage(), e);
            }
        }

        @Override
        public Path finish(GisOutputTarget target) {
            try {
                if (!Files.exists(stageGpkg)) {
                    throw new GisDriverException("GeoPackage 未写入任何图层数据");
                }
                if (target.isStream()) {
                    Files.copy(stageGpkg, target.outputStream().orElseThrow());
                    return null;
                }
                Path outPath = target.path().orElseThrow();
                if (target.isZipPath()) {
                    Path zipDir = stageGpkg.getParent().resolve("gpkg-zip");
                    Files.createDirectories(zipDir);
                    Files.copy(stageGpkg, zipDir.resolve("export.gpkg"), StandardCopyOption.REPLACE_EXISTING);
                    ZipUtils.zipDirectory(zipDir, outPath);
                    return outPath;
                }
                if (outPath.getParent() != null) {
                    Files.createDirectories(outPath.getParent());
                }
                Files.copy(stageGpkg, outPath, StandardCopyOption.REPLACE_EXISTING);
                return outPath;
            } catch (IOException e) {
                throw new GisDriverException("输出 GeoPackage 文件失败: " + e.getMessage(), e);
            }
        }

        @Override
        public void close() {
            // 暂存文件由外层 TempWorkspace 清理
        }

        private void writeFeature(SimpleFeatureWriter writer,
                                  String layerName,
                                  GisRecord rec,
                                  long fidSeq,
                                  List<LayerWriteSchema.FieldDef> fields,
                                  Envelope boundsAccumulator) throws IOException {
            SimpleFeature feature = writer.next();
            // 显式设置数值型 FID（layerName.seq），彻底兼容 Spring Boot 3.3.x 携带的 sqlite-jdbc 3.45+
            String providedFid = layerName + "." + fidSeq;
            feature.getUserData().put(Hints.USE_PROVIDED_FID, Boolean.TRUE);
            feature.getUserData().put(Hints.PROVIDED_FID, providedFid);
            if (feature.getIdentifier() instanceof FeatureIdImpl fidImpl) {
                fidImpl.setID(providedFid);
            }
            Geometry geom = rec.getGeometry();
            feature.setDefaultGeometry(geom);
            if (geom != null && !geom.isEmpty()) {
                boundsAccumulator.expandToInclude(geom.getEnvelopeInternal());
            }
            for (LayerWriteSchema.FieldDef f : fields) {
                Object val = rec.getAttributes().get(f.name());
                feature.setAttribute(f.name(), normalizeValue(val, normalizeType(f.javaType())));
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

        private Class<? extends Geometry> resolveGeomType(Class<? extends Geometry> declared, GisRecord firstRecord) {
            if (declared != null && declared != Geometry.class) {
                return declared;
            }
            if (firstRecord != null && firstRecord.getGeometry() != null) {
                return firstRecord.getGeometry().getClass();
            }
            return Geometry.class;
        }

        private CoordinateReferenceSystem resolveGeoToolsCrs(LayerWriteSchema schema, int effectiveSrid) throws Exception {
            if (effectiveSrid > 0) {
                if (options.crsTransformer() instanceof GeoToolsCrsTransformer gt) {
                    return gt.decodeSrid(effectiveSrid);
                }
                return CRS.decode("EPSG:" + effectiveSrid, true);
            }
            if (schema.crsWkt() != null && !schema.crsWkt().isBlank()) {
                return CRS.parseWKT(schema.crsWkt());
            }
            return CRS.decode("EPSG:4326", true);
        }

        private Class<?> normalizeType(Class<?> javaType) {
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

        private Object normalizeValue(Object val, Class<?> targetType) {
            if (val == null) {
                return null;
            }
            if (targetType == String.class) {
                return String.valueOf(val);
            }
            if (targetType == Integer.class && val instanceof Number n) {
                return n.intValue();
            }
            if (targetType == Long.class && val instanceof Number n) {
                return n.longValue();
            }
            if (targetType == Double.class && val instanceof Number n) {
                return n.doubleValue();
            }
            return val;
        }
    }
}
