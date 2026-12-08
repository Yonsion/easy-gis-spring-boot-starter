package com.yonsion.easygis.mapping;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 静态 YAML/JSON 全局映射配置容器（第 3 级优先级），键名可为图层名或 POJO 简名/全限定类名。
 */
public class GlobalMappingConfig {

    private Map<String, LayerMappingConfig> layers = new LinkedHashMap<>();

    public static GlobalMappingConfig empty() {
        return new GlobalMappingConfig();
    }

    public GlobalMappingConfig register(String key, LayerMappingConfig config) {
        if (key != null && config != null) {
            layers.put(key, config);
        }
        return this;
    }

    public LayerMappingConfig find(String layerName, Class<?> targetType) {
        if (layerName != null) {
            for (Map.Entry<String, LayerMappingConfig> entry : layers.entrySet()) {
                if (entry.getKey().equalsIgnoreCase(layerName)) {
                    return entry.getValue();
                }
            }
        }
        if (targetType != null) {
            String fullName = targetType.getName();
            String simpleName = targetType.getSimpleName();
            for (Map.Entry<String, LayerMappingConfig> entry : layers.entrySet()) {
                if (entry.getKey().equalsIgnoreCase(fullName) || entry.getKey().equalsIgnoreCase(simpleName)) {
                    return entry.getValue();
                }
            }
        }
        return null;
    }

    public Map<String, LayerMappingConfig> getLayers() {
        return layers;
    }

    public void setLayers(Map<String, LayerMappingConfig> layers) {
        this.layers = layers != null ? new LinkedHashMap<>(layers) : new LinkedHashMap<>();
    }
}
