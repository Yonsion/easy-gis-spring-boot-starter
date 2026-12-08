package com.yonsion.easygis.mapping;

import com.yonsion.easygis.model.GeometryFormat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 单字段双向映射规则模型，供 MappingConfig、MappingTemplate 与 GlobalMappingConfig 共用。
 */
public class FieldMappingRule {

    private String gisField;
    private String javaProperty;
    private List<String> aliases = new ArrayList<>();
    private String converter;
    private String format;
    private Map<String, String> dictionary = new LinkedHashMap<>();
    private Boolean ignore;
    private Boolean geometry;
    private GeometryFormat geometryFormat;
    private Boolean id;
    private Integer length;
    private Integer precision;
    private Boolean nullable;
    private Integer order;

    public FieldMappingRule() {
    }

    public static FieldMappingRule of(String gisField, String javaProperty) {
        FieldMappingRule rule = new FieldMappingRule();
        rule.setGisField(gisField);
        rule.setJavaProperty(javaProperty);
        return rule;
    }

    public static FieldMappingRule geometry(String gisField, String javaProperty, GeometryFormat format) {
        FieldMappingRule rule = of(gisField, javaProperty);
        rule.setGeometry(true);
        rule.setGeometryFormat(format);
        return rule;
    }

    public FieldMappingRule alias(String alias) {
        if (alias != null && !alias.isBlank()) {
            this.aliases.add(alias);
        }
        return this;
    }

    public FieldMappingRule converter(String converter) {
        this.converter = converter;
        return this;
    }

    public FieldMappingRule format(String format) {
        this.format = format;
        return this;
    }

    public FieldMappingRule dict(String gisCode, String javaLabel) {
        this.dictionary.put(gisCode, javaLabel);
        return this;
    }

    public FieldMappingRule dictionary(Map<String, String> dictionary) {
        this.dictionary = dictionary != null ? new LinkedHashMap<>(dictionary) : new LinkedHashMap<>();
        return this;
    }

    public FieldMappingRule ignore(boolean ignore) {
        this.ignore = ignore;
        return this;
    }

    public FieldMappingRule id(boolean id) {
        this.id = id;
        return this;
    }

    public String getGisField() {
        return gisField;
    }

    public void setGisField(String gisField) {
        this.gisField = gisField;
    }

    public String getJavaProperty() {
        return javaProperty;
    }

    public void setJavaProperty(String javaProperty) {
        this.javaProperty = javaProperty;
    }

    public List<String> getAliases() {
        return aliases;
    }

    public void setAliases(List<String> aliases) {
        this.aliases = aliases != null ? new ArrayList<>(aliases) : new ArrayList<>();
    }

    public String getConverter() {
        return converter;
    }

    public void setConverter(String converter) {
        this.converter = converter;
    }

    public String getFormat() {
        return format;
    }

    public void setFormat(String format) {
        this.format = format;
    }

    public Map<String, String> getDictionary() {
        return dictionary;
    }

    public void setDictionary(Map<String, String> dictionary) {
        this.dictionary = dictionary != null ? new LinkedHashMap<>(dictionary) : new LinkedHashMap<>();
    }

    public Boolean getIgnore() {
        return ignore;
    }

    public void setIgnore(Boolean ignore) {
        this.ignore = ignore;
    }

    public Boolean getGeometry() {
        return geometry;
    }

    public void setGeometry(Boolean geometry) {
        this.geometry = geometry;
    }

    public GeometryFormat getGeometryFormat() {
        return geometryFormat;
    }

    public void setGeometryFormat(GeometryFormat geometryFormat) {
        this.geometryFormat = geometryFormat;
    }

    public Boolean getId() {
        return id;
    }

    public void setId(Boolean id) {
        this.id = id;
    }

    public Integer getLength() {
        return length;
    }

    public void setLength(Integer length) {
        this.length = length;
    }

    public Integer getPrecision() {
        return precision;
    }

    public void setPrecision(Integer precision) {
        this.precision = precision;
    }

    public Boolean getNullable() {
        return nullable;
    }

    public void setNullable(Boolean nullable) {
        this.nullable = nullable;
    }

    public Integer getOrder() {
        return order;
    }

    public void setOrder(Integer order) {
        this.order = order;
    }
}
