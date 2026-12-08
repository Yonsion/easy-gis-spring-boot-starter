package com.yonsion.easygis.driver.geopackage;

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
import org.geotools.api.data.DataStore;
import org.geotools.api.data.Query;
import org.geotools.api.data.SimpleFeatureSource;
import org.geotools.api.feature.simple.SimpleFeature;
import org.geotools.api.feature.simple.SimpleFeatureType;
import org.geotools.api.feature.type.AttributeDescriptor;
import org.geotools.api.feature.type.GeometryDescriptor;
import org.geotools.data.simple.SimpleFeatureIterator;
import org.geotools.feature.FeatureTypes;
import org.geotools.geometry.jts.ReferencedEnvelope;
import org.geotools.geopkg.GeoPkgDataStoreFactory;
import org.locationtech.jts.geom.Geometry;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * 纯 Java GeoPackage（.gpkg）读取驱动（基于 GeoTools gt-geopkg），天然支持单文件多图层元数据预览与流式读取。
 */
public class GeoPackageDataReader implements GisDataReader {

    @Override
    public boolean supports(GisFormat format) {
        return format == GisFormat.GEO_PACKAGE;
    }

    @Override
    public GisDatasetMetadata readMetadata(Path resolvedPath, DriverOptions options) {
        DataStore store = openStore(resolvedPath);
        try {
            String[] typeNames = store.getTypeNames();
            List<GisLayerMetadata> layers = new ArrayList<>();
            for (String typeName : typeNames) {
                SimpleFeatureSource source = store.getFeatureSource(typeName);
                SimpleFeatureType schema = source.getSchema();
                GeometryDescriptor geomDesc = schema.getGeometryDescriptor();
                String geomCol = geomDesc != null ? geomDesc.getLocalName() : "geom";
                String geomType = geomDesc != null && geomDesc.getType() != null
                        ? geomDesc.getType().getBinding().getSimpleName() : "Geometry";
                CrsInfo crsInfo = GeoToolsCrsTransformer.fromGeoToolsCrs(schema.getCoordinateReferenceSystem(), null);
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
                layers.add(new GisLayerMetadata(typeName, geomCol, geomType, count, extent, crsInfo, fields));
            }
            return new GisDatasetMetadata(GisFormat.GEO_PACKAGE, resolvedPath.getFileName().toString(), layers);
        } catch (Exception e) {
            throw new GisDriverException("读取 GeoPackage 元数据失败: " + resolvedPath + " -> " + e.getMessage(), e);
        } finally {
            store.dispose();
        }
    }

    @Override
    public CloseableIterator<GisRecord> openLayer(Path resolvedPath, DriverReadRequest request) {
        DataStore store = openStore(resolvedPath);
        SimpleFeatureIterator iterator = null;
        boolean handedOff = false;
        try {
            String[] typeNames = store.getTypeNames();
            if (typeNames.length == 0) {
                throw new GisDriverException("GeoPackage 中不存在任何图层: " + resolvedPath);
            }
            String targetLayer = resolveLayerName(typeNames, request.layerName());
            SimpleFeatureSource source = store.getFeatureSource(targetLayer);
            SimpleFeatureType schema = source.getSchema();
            CrsInfo crsInfo = GeoToolsCrsTransformer.fromGeoToolsCrs(schema.getCoordinateReferenceSystem(), null);
            iterator = source.getFeatures(Query.ALL).features();

            SimpleFeatureIterator finalIterator = iterator;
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
                    return new GisRecord(targetLayer, feature.getID(), rowNumber, geom, attrs, crsInfo);
                }

                @Override
                public void close() {
                    if (!closed) {
                        closed = true;
                        try {
                            finalIterator.close();
                        } finally {
                            store.dispose();
                        }
                    }
                }
            };
        } catch (GisDriverException e) {
            throw e;
        } catch (Exception e) {
            throw new GisDriverException("打开 GeoPackage 图层失败: " + resolvedPath + " -> " + e.getMessage(), e);
        } finally {
            if (!handedOff) {
                try {
                    if (iterator != null) {
                        iterator.close();
                    }
                } finally {
                    store.dispose();
                }
            }
        }
    }

    private DataStore openStore(Path path) {
        try {
            Map<String, Object> params = new HashMap<>();
            params.put(GeoPkgDataStoreFactory.DBTYPE.key, "geopkg");
            params.put(GeoPkgDataStoreFactory.DATABASE.key, path.toAbsolutePath().toString());
            params.put(GeoPkgDataStoreFactory.READ_ONLY.key, Boolean.TRUE);
            DataStore store = new GeoPkgDataStoreFactory().createDataStore(params);
            if (store == null) {
                throw new GisDriverException("无法创建 GeoPackage DataStore: " + path);
            }
            return store;
        } catch (IOException e) {
            throw new GisDriverException("无法打开 GeoPackage 文件: " + path, e);
        }
    }

    private String resolveLayerName(String[] typeNames, String requested) {
        if (requested == null || requested.isBlank()) {
            return typeNames[0];
        }
        for (String name : typeNames) {
            if (name.equalsIgnoreCase(requested)) {
                return name;
            }
        }
        throw new GisDriverException("GeoPackage 中未找到指定图层: " + requested);
    }
}
