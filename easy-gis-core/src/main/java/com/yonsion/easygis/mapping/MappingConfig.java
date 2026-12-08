package com.yonsion.easygis.mapping;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 运行时显式映射配置（第 1 级最高优先级），通常由前端字段拖拽或编程式覆盖构造。
 */
public class MappingConfig {

    private LayerMappingConfig defaultLayer = new LayerMappingConfig();
    private Map<String, LayerMappingConfig> layers = new LinkedHashMap<>();

    public static MappingConfig create() {
        return new MappingConfig();
    }

    public MappingConfig map(String gisField, String javaProperty) {
        defaultLayer.map(gisField, javaProperty);
        return this;
    }

    public MappingConfig field(FieldMappingRule rule) {
        defaultLayer.addField(rule);
        return this;
    }

    public MappingConfig geometryField(String gisField) {
        defaultLayer.setGeometryField(gisField);
        return this;
    }

    public MappingConfig layer(String layerName, LayerMappingConfig config) {
        if (layerName != null && config != null) {
            config.setLayerName(layerName);
            layers.put(layerName, config);
        }
        return this;
    }

    public LayerMappingConfig resolveForLayer(String layerName) {
        if (layerName != null) {
            for (Map.Entry<String, LayerMappingConfig> e : layers.entrySet()) {
                if (e.getKey().equalsIgnoreCase(layerName)) {
                    return e.getValue();
                }
            }
        }
        return defaultLayer;
    }

    public LayerMappingConfig getDefaultLayer() {
        return defaultLayer;
    }

    public void setDefaultLayer(LayerMappingConfig defaultLayer) {
        this.defaultLayer = defaultLayer != null ? defaultLayer : new LayerMappingConfig();
    }

    public Map<String, LayerMappingConfig> getLayers() {
        return layers;
    }

    public void setLayers(Map<String, LayerMappingConfig> layers) {
        this.layers = layers != null ? new LinkedHashMap<>(layers) : new LinkedHashMap<>();
    }
}
