package com.yonsion.easygis.filter;

import com.yonsion.easygis.exception.EasyGisException;
import com.yonsion.easygis.model.GisRecord;
import org.geotools.api.feature.simple.SimpleFeature;
import org.geotools.api.feature.simple.SimpleFeatureType;
import org.geotools.api.filter.Filter;
import org.geotools.feature.simple.SimpleFeatureBuilder;
import org.geotools.feature.simple.SimpleFeatureTypeBuilder;
import org.geotools.filter.text.cql2.CQLException;
import org.geotools.filter.text.ecql.ECQL;
import org.locationtech.jts.geom.Geometry;

import java.util.Map;

/**
 * 基于 GeoTools ECQL 的统一属性过滤求值器，保证 SHP / FileGDB / GPKG / GeoJSON / MDB 行为完全一致。
 */
public final class EcqlFilterEvaluator {

    private final Filter compiledFilter;

    private EcqlFilterEvaluator(Filter compiledFilter) {
        this.compiledFilter = compiledFilter;
    }

    public static EcqlFilterEvaluator compile(String ecql) {
        if (ecql == null || ecql.isBlank()) {
            return null;
        }
        try {
            return new EcqlFilterEvaluator(ECQL.toFilter(ecql));
        } catch (CQLException e) {
            throw new EasyGisException("FILTER_ECQL_SYNTAX", "ECQL 表达式语法错误: " + ecql + " -> " + e.getMessage(), e);
        }
    }

    public Filter getCompiledFilter() {
        return compiledFilter;
    }

    /**
     * 对驱动无关的 {@link GisRecord} 执行 ECQL 条件评估。
     */
    public boolean matches(GisRecord record) {
        if (compiledFilter == null) {
            return true;
        }
        SimpleFeatureTypeBuilder tb = new SimpleFeatureTypeBuilder();
        tb.setName(record.getLayerName() != null ? record.getLayerName() : "feature");
        tb.add("geom", Geometry.class);
        for (Map.Entry<String, Object> entry : record.getAttributes().entrySet()) {
            Object val = entry.getValue();
            Class<?> binding = val != null ? val.getClass() : Object.class;
            tb.add(entry.getKey(), binding);
        }
        SimpleFeatureType featureType = tb.buildFeatureType();
        SimpleFeatureBuilder fb = new SimpleFeatureBuilder(featureType);
        fb.set("geom", record.getGeometry());
        for (Map.Entry<String, Object> entry : record.getAttributes().entrySet()) {
            fb.set(entry.getKey(), entry.getValue());
        }
        SimpleFeature feature = fb.buildFeature(record.getFid());
        return compiledFilter.evaluate(feature);
    }
}
