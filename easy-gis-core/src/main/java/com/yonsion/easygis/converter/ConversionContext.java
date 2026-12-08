package com.yonsion.easygis.converter;

import com.yonsion.easygis.model.GeometryFormat;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 双向字段转换上下文，在导入（TO_JAVA）和导出（TO_GIS）过程中传递给 {@link FieldConverter}。
 */
public final class ConversionContext {

    private final String layerName;
    private final String gisFieldName;
    private final String javaPropertyName;
    private final Class<?> javaType;
    private final Class<?> gisType;
    private final String format;
    private final Charset charset;
    private final Map<String, String> dictionary;
    private final Integer srid;
    private final GeometryFormat geometryFormat;
    private final ConversionDirection direction;

    private ConversionContext(Builder builder) {
        this.layerName = builder.layerName;
        this.gisFieldName = builder.gisFieldName;
        this.javaPropertyName = builder.javaPropertyName;
        this.javaType = builder.javaType;
        this.gisType = builder.gisType;
        this.format = builder.format;
        this.charset = builder.charset != null ? builder.charset : StandardCharsets.UTF_8;
        this.dictionary = builder.dictionary != null
                ? Collections.unmodifiableMap(new LinkedHashMap<>(builder.dictionary))
                : Map.of();
        this.srid = builder.srid;
        this.geometryFormat = builder.geometryFormat != null ? builder.geometryFormat : GeometryFormat.AUTO;
        this.direction = builder.direction != null ? builder.direction : ConversionDirection.TO_JAVA;
    }

    public static Builder builder() {
        return new Builder();
    }

    public String getLayerName() {
        return layerName;
    }

    public String getGisFieldName() {
        return gisFieldName;
    }

    public String getJavaPropertyName() {
        return javaPropertyName;
    }

    public Class<?> getJavaType() {
        return javaType;
    }

    public Class<?> getGisType() {
        return gisType;
    }

    public String getFormat() {
        return format;
    }

    public Charset getCharset() {
        return charset;
    }

    public Map<String, String> getDictionary() {
        return dictionary;
    }

    public Integer getSrid() {
        return srid;
    }

    public GeometryFormat getGeometryFormat() {
        return geometryFormat;
    }

    public ConversionDirection getDirection() {
        return direction;
    }

    public static final class Builder {
        private String layerName;
        private String gisFieldName;
        private String javaPropertyName;
        private Class<?> javaType;
        private Class<?> gisType;
        private String format;
        private Charset charset = StandardCharsets.UTF_8;
        private Map<String, String> dictionary = Map.of();
        private Integer srid;
        private GeometryFormat geometryFormat = GeometryFormat.AUTO;
        private ConversionDirection direction = ConversionDirection.TO_JAVA;

        public Builder layerName(String layerName) {
            this.layerName = layerName;
            return this;
        }

        public Builder gisFieldName(String gisFieldName) {
            this.gisFieldName = gisFieldName;
            return this;
        }

        public Builder javaPropertyName(String javaPropertyName) {
            this.javaPropertyName = javaPropertyName;
            return this;
        }

        public Builder javaType(Class<?> javaType) {
            this.javaType = javaType;
            return this;
        }

        public Builder gisType(Class<?> gisType) {
            this.gisType = gisType;
            return this;
        }

        public Builder format(String format) {
            this.format = format;
            return this;
        }

        public Builder charset(Charset charset) {
            this.charset = charset;
            return this;
        }

        public Builder dictionary(Map<String, String> dictionary) {
            this.dictionary = dictionary;
            return this;
        }

        public Builder srid(Integer srid) {
            this.srid = srid;
            return this;
        }

        public Builder geometryFormat(GeometryFormat geometryFormat) {
            this.geometryFormat = geometryFormat;
            return this;
        }

        public Builder direction(ConversionDirection direction) {
            this.direction = direction;
            return this;
        }

        public ConversionContext build() {
            return new ConversionContext(this);
        }
    }
}
