package com.yonsion.easygis.driver.shapefile;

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
import org.geotools.api.data.Query;
import org.geotools.api.data.SimpleFeatureSource;
import org.geotools.api.feature.simple.SimpleFeature;
import org.geotools.api.feature.simple.SimpleFeatureType;
import org.geotools.api.feature.type.AttributeDescriptor;
import org.geotools.api.feature.type.GeometryDescriptor;
import org.geotools.data.shapefile.ShapefileDataStore;
import org.geotools.data.simple.SimpleFeatureCollection;
import org.geotools.data.simple.SimpleFeatureIterator;
import org.geotools.feature.FeatureTypes;
import org.geotools.geometry.jts.ReferencedEnvelope;
import org.locationtech.jts.geom.Geometry;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.stream.Stream;

/**
 * 纯 Java Shapefile 读取驱动（基于 GeoTools）：
 * <ul>
 *     <li>支持单 .shp 文件及解压后含多图层的目录/.zip</li>
 *     <li>自动读取 .cpg 编码声明（支持 UTF-8 / GBK / GB18030 / ISO-8859-1）并兜底使用配置字符集</li>
 *     <li>自动读取 .prj 坐标系定义</li>
 * </ul>
 */
public class ShapefileDataReader implements GisDataReader {

    @Override
    public boolean supports(GisFormat format) {
        return format == GisFormat.SHAPEFILE;
    }

    @Override
    public GisDatasetMetadata readMetadata(Path resolvedPath, DriverOptions options) {
        List<Path> shpFiles = discoverShpFiles(resolvedPath);
        if (shpFiles.isEmpty()) {
            throw new GisDriverException("未在路径中找到任何 .shp 文件: " + resolvedPath);
        }

        List<GisLayerMetadata> layers = new ArrayList<>();
        for (Path shp : shpFiles) {
            layers.add(inspectSingleShp(shp, options));
        }
        return new GisDatasetMetadata(GisFormat.SHAPEFILE, resolvedPath.getFileName().toString(), layers);
    }

    @Override
    public CloseableIterator<GisRecord> openLayer(Path resolvedPath, DriverReadRequest request) {
        List<Path> shpFiles = discoverShpFiles(resolvedPath);
        if (shpFiles.isEmpty()) {
            throw new GisDriverException("未在路径中找到任何 .shp 文件: " + resolvedPath);
        }
        Path targetShp = selectLayerFile(shpFiles, request.layerName());
        Charset charset = detectCharset(targetShp, request.options() != null ? request.options().getCharset() : StandardCharsets.UTF_8);

        ShapefileDataStore store = null;
        SimpleFeatureIterator featureIterator = null;
        boolean handedOff = false;
        try {
            store = new ShapefileDataStore(targetShp.toUri().toURL());
            store.setCharset(charset);
            String typeName = store.getTypeNames()[0];
            SimpleFeatureSource source = store.getFeatureSource(typeName);
            SimpleFeatureType schema = source.getSchema();
            CrsInfo crsInfo = readCrsInfo(targetShp, schema);

            SimpleFeatureCollection collection = source.getFeatures(Query.ALL);
            featureIterator = collection.features();

            ShapefileDataStore finalStore = store;
            SimpleFeatureIterator finalIterator = featureIterator;
            String layerName = stripExtension(targetShp.getFileName().toString());
            handedOff = true;
            return new CloseableIterator<>() {
                private long rowNumber = 0L;
                private boolean closed = false;

                @Override
                public boolean hasNext() {
                    if (closed) {
                        return false;
                    }
                    boolean has = finalIterator.hasNext();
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
                    SimpleFeature feature = finalIterator.next();
                    rowNumber++;
                    Geometry geom = (Geometry) feature.getDefaultGeometry();
                    if (geom != null && crsInfo.srid() != null && crsInfo.srid() > 0 && geom.getSRID() <= 0) {
                        geom.setSRID(crsInfo.srid());
                    }
                    Map<String, Object> attrs = new LinkedHashMap<>();
                    for (AttributeDescriptor desc : schema.getAttributeDescriptors()) {
                        if (desc instanceof GeometryDescriptor) {
                            continue;
                        }
                        attrs.put(desc.getLocalName(), feature.getAttribute(desc.getLocalName()));
                    }
                    return new GisRecord(layerName, feature.getID(), rowNumber, geom, attrs, crsInfo);
                }

                @Override
                public void close() {
                    if (!closed) {
                        closed = true;
                        try {
                            finalIterator.close();
                        } finally {
                            finalStore.dispose();
                        }
                    }
                }
            };
        } catch (Exception e) {
            throw new GisDriverException("打开 Shapefile 图层失败: " + targetShp + " -> " + e.getMessage(), e);
        } finally {
            if (!handedOff) {
                try {
                    if (featureIterator != null) {
                        featureIterator.close();
                    }
                } finally {
                    if (store != null) {
                        store.dispose();
                    }
                }
            }
        }
    }

    private GisLayerMetadata inspectSingleShp(Path shpFile, DriverOptions options) {
        Charset charset = detectCharset(shpFile, options != null ? options.getCharset() : StandardCharsets.UTF_8);
        ShapefileDataStore store = null;
        try {
            store = new ShapefileDataStore(shpFile.toUri().toURL());
            store.setCharset(charset);
            String typeName = store.getTypeNames()[0];
            SimpleFeatureSource source = store.getFeatureSource(typeName);
            SimpleFeatureType schema = source.getSchema();

            GeometryDescriptor geomDesc = schema.getGeometryDescriptor();
            String geomCol = geomDesc != null ? geomDesc.getLocalName() : "the_geom";
            String geomType = geomDesc != null && geomDesc.getType() != null
                    ? geomDesc.getType().getBinding().getSimpleName() : "Geometry";

            CrsInfo crsInfo = readCrsInfo(shpFile, schema);
            long count = source.getCount(Query.ALL);
            ReferencedEnvelope bounds = source.getBounds();
            BoundingBox extent = (bounds != null && !bounds.isEmpty())
                    ? new BoundingBox(bounds.getMinX(), bounds.getMinY(), bounds.getMaxX(), bounds.getMaxY(), crsInfo.srid())
                    : null;

            List<GisFieldSchema> fields = new ArrayList<>();
            for (AttributeDescriptor desc : schema.getAttributeDescriptors()) {
                if (desc instanceof GeometryDescriptor) {
                    continue;
                }
                Class<?> binding = desc.getType().getBinding();
                int length = FeatureTypes.getFieldLength(desc);
                fields.add(new GisFieldSchema(
                        desc.getLocalName(),
                        binding.getSimpleName(),
                        binding.getName(),
                        length > 0 ? length : null,
                        null,
                        desc.isNillable()
                ));
            }
            return new GisLayerMetadata(
                    stripExtension(shpFile.getFileName().toString()),
                    geomCol,
                    geomType,
                    count,
                    extent,
                    crsInfo,
                    fields
            );
        } catch (Exception e) {
            throw new GisDriverException("读取 Shapefile 元数据失败: " + shpFile + " -> " + e.getMessage(), e);
        } finally {
            if (store != null) {
                store.dispose();
            }
        }
    }

    private CrsInfo readCrsInfo(Path shpFile, SimpleFeatureType schema) {
        String rawPrj = null;
        Path prjFile = siblingWithExt(shpFile, ".prj");
        if (Files.isRegularFile(prjFile)) {
            try {
                rawPrj = Files.readString(prjFile, StandardCharsets.UTF_8).trim();
            } catch (IOException ignored) {
            }
        }
        return GeoToolsCrsTransformer.fromGeoToolsCrs(schema.getCoordinateReferenceSystem(), rawPrj);
    }

    public static Charset detectCharset(Path shpFile, Charset fallback) {
        Path cpgFile = siblingWithExt(shpFile, ".cpg");
        if (Files.isRegularFile(cpgFile)) {
            try {
                String content = Files.readString(cpgFile, StandardCharsets.US_ASCII).trim();
                if (!content.isEmpty()) {
                    // 兼容常见 ESRI 代码页写法（如 "936" -> GBK, "UTF-8" -> UTF-8）
                    String upper = content.toUpperCase(Locale.ROOT);
                    if (upper.equals("936") || upper.equals("CP936") || upper.equals("GBK")) {
                        return Charset.forName("GBK");
                    }
                    if (upper.equals("UTF8") || upper.equals("UTF-8") || upper.equals("65001")) {
                        return StandardCharsets.UTF_8;
                    }
                    if (Charset.isSupported(content)) {
                        return Charset.forName(content);
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return fallback != null ? fallback : StandardCharsets.UTF_8;
    }

    private List<Path> discoverShpFiles(Path resolvedPath) {
        if (Files.isRegularFile(resolvedPath)) {
            return List.of(resolvedPath);
        }
        try (Stream<Path> walk = Files.walk(resolvedPath, 4)) {
            return walk.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".shp"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .toList();
        } catch (IOException e) {
            throw new GisDriverException("扫描 Shapefile 目录失败: " + resolvedPath, e);
        }
    }

    private Path selectLayerFile(List<Path> shpFiles, String layerName) {
        if (layerName == null || layerName.isBlank()) {
            return shpFiles.get(0);
        }
        for (Path shp : shpFiles) {
            String name = stripExtension(shp.getFileName().toString());
            if (name.equalsIgnoreCase(layerName)) {
                return shp;
            }
        }
        throw new GisDriverException("在 Shapefile 数据集中未找到指定图层: " + layerName);
    }

    private static Path siblingWithExt(Path file, String ext) {
        String name = file.getFileName().toString();
        String base = stripExtension(name);
        Path parent = file.getParent();
        Path exact = parent.resolve(base + ext);
        if (Files.isRegularFile(exact)) {
            return exact;
        }
        return parent.resolve(base + ext.toUpperCase(Locale.ROOT));
    }

    private static String stripExtension(String fileName) {
        int idx = fileName.lastIndexOf('.');
        return idx > 0 ? fileName.substring(0, idx) : fileName;
    }
}
