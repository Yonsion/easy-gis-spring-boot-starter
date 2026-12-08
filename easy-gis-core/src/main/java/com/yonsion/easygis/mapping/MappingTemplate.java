package com.yonsion.easygis.mapping;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 可复用的双向导入/导出映射模板，可通过 {@link MappingTemplateCodec} 执行 JSON / YAML 双向序列化。
 */
public class MappingTemplate {

    private String version = "1.0";
    private String name;
    private String description;
    private Integer defaultSourceSrid;
    private Integer targetSrid;
    private String charset;
    private String geometryField;
    private List<FieldMappingRule> fields = new ArrayList<>();
    private Map<String, LayerMappingConfig> layers = new LinkedHashMap<>();

    public MappingConfig toMappingConfig() {
        MappingConfig config = new MappingConfig();
        LayerMappingConfig def = new LayerMappingConfig();
        def.setDefaultSourceSrid(defaultSourceSrid);
        def.setTargetSrid(targetSrid);
        def.setCharset(charset);
        def.setGeometryField(geometryField);
        def.setFields(fields);
        config.setDefaultLayer(def);
        config.setLayers(layers);
        return config;
    }

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Integer getDefaultSourceSrid() {
        return defaultSourceSrid;
    }

    public void setDefaultSourceSrid(Integer defaultSourceSrid) {
        this.defaultSourceSrid = defaultSourceSrid;
    }

    public Integer getTargetSrid() {
        return targetSrid;
    }

    public void setTargetSrid(Integer targetSrid) {
        this.targetSrid = targetSrid;
    }

    public String getCharset() {
        return charset;
    }

    public void setCharset(String charset) {
        this.charset = charset;
    }

    public String getGeometryField() {
        return geometryField;
    }

    public void setGeometryField(String geometryField) {
        this.geometryField = geometryField;
    }

    public List<FieldMappingRule> getFields() {
        return fields;
    }

    public void setFields(List<FieldMappingRule> fields) {
        this.fields = fields != null ? new ArrayList<>(fields) : new ArrayList<>();
    }

    public Map<String, LayerMappingConfig> getLayers() {
        return layers;
    }

    public void setLayers(Map<String, LayerMappingConfig> layers) {
        this.layers = layers != null ? new LinkedHashMap<>(layers) : new LinkedHashMap<>();
    }
}
