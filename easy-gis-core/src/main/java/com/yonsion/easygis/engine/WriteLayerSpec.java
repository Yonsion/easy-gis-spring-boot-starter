package com.yonsion.easygis.engine;

import com.yonsion.easygis.mapping.MappingConfig;
import com.yonsion.easygis.mapping.MappingTemplate;
import org.locationtech.jts.geom.Geometry;

import java.nio.charset.Charset;
import java.util.Map;

/**
 * 多图层导出时单个图层的写出配置规格。
 */
public final class WriteLayerSpec<T> {

    private final String layerName;
    private final Class<T> sourceType;
    private MappingConfig mappingConfig;
    private Integer sourceSrid;
    private Integer targetSrid;
    private Charset charset;
    private Class<? extends Geometry> geometryType;

    private WriteLayerSpec(String layerName, Class<T> sourceType) {
        this.layerName = layerName;
        this.sourceType = sourceType;
    }

    public static <T> WriteLayerSpec<T> of(String layerName, Class<T> sourceType) {
        return new WriteLayerSpec<>(layerName, sourceType);
    }

    @SuppressWarnings("unchecked")
    public static WriteLayerSpec<Map<String, Object>> ofMap(String layerName) {
        return new WriteLayerSpec<>(layerName, (Class<Map<String, Object>>) (Class<?>) Map.class);
    }

    public WriteLayerSpec<T> mappingConfig(MappingConfig mappingConfig) {
        this.mappingConfig = mappingConfig;
        return this;
    }

    public WriteLayerSpec<T> mappingTemplate(MappingTemplate template) {
        this.mappingConfig = template != null ? template.toMappingConfig() : null;
        return this;
    }

    public WriteLayerSpec<T> sourceSrid(Integer sourceSrid) {
        this.sourceSrid = sourceSrid;
        return this;
    }

    public WriteLayerSpec<T> targetSrid(Integer targetSrid) {
        this.targetSrid = targetSrid;
        return this;
    }

    public WriteLayerSpec<T> charset(Charset charset) {
        this.charset = charset;
        return this;
    }

    public WriteLayerSpec<T> geometryType(Class<? extends Geometry> geometryType) {
        this.geometryType = geometryType;
        return this;
    }

    public String getLayerName() {
        return layerName;
    }

    public Class<T> getSourceType() {
        return sourceType;
    }

    public MappingConfig getMappingConfig() {
        return mappingConfig;
    }

    public Integer getSourceSrid() {
        return sourceSrid;
    }

    public Integer getTargetSrid() {
        return targetSrid;
    }

    public Charset getCharset() {
        return charset;
    }

    public Class<? extends Geometry> getGeometryType() {
        return geometryType;
    }
}
