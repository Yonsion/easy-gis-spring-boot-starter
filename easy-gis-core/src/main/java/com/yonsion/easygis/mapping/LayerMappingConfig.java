package com.yonsion.easygis.mapping;

import java.util.ArrayList;
import java.util.List;

/**
 * 单图层映射配置模型。
 */
public class LayerMappingConfig {

    private String layerName;
    private String geometryField;
    private Integer defaultSourceSrid;
    private Integer targetSrid;
    private String charset;
    private List<FieldMappingRule> fields = new ArrayList<>();

    public LayerMappingConfig() {
    }

    public LayerMappingConfig(String layerName) {
        this.layerName = layerName;
    }

    public LayerMappingConfig addField(FieldMappingRule rule) {
        if (rule != null) {
            this.fields.add(rule);
        }
        return this;
    }

    public LayerMappingConfig map(String gisField, String javaProperty) {
        return addField(FieldMappingRule.of(gisField, javaProperty));
    }

    public String getLayerName() {
        return layerName;
    }

    public void setLayerName(String layerName) {
        this.layerName = layerName;
    }

    public String getGeometryField() {
        return geometryField;
    }

    public void setGeometryField(String geometryField) {
        this.geometryField = geometryField;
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

    public List<FieldMappingRule> getFields() {
        return fields;
    }

    public void setFields(List<FieldMappingRule> fields) {
        this.fields = fields != null ? new ArrayList<>(fields) : new ArrayList<>();
    }
}
