package com.yonsion.easygis.engine;

import com.yonsion.easygis.filter.BBoxFilter;
import com.yonsion.easygis.filter.GisReadFilter;
import com.yonsion.easygis.mapping.MappingConfig;
import com.yonsion.easygis.mapping.MappingTemplate;

import java.nio.charset.Charset;

/**
 * 单图层独立读取规格，用于多图层场景下按图层名分别配置目标 POJO/Map、映射、过滤与消费者。
 */
public final class LayerReadSpec<T> {

    private final String layerName;
    private final Class<T> targetType;
    private MappingConfig mappingConfig;
    private Integer defaultSourceSrid;
    private Integer targetSrid;
    private String cqlFilter;
    private BBoxFilter bboxFilter;
    private Charset charset;
    private Integer batchSize;
    private BatchConsumer<T> consumer;

    private LayerReadSpec(String layerName, Class<T> targetType) {
        this.layerName = layerName;
        this.targetType = targetType;
    }

    public static <T> LayerReadSpec<T> of(String layerName, Class<T> targetType) {
        return new LayerReadSpec<>(layerName, targetType);
    }

    public LayerReadSpec<T> mappingConfig(MappingConfig mappingConfig) {
        this.mappingConfig = mappingConfig;
        return this;
    }

    public LayerReadSpec<T> mappingTemplate(MappingTemplate template) {
        this.mappingConfig = template != null ? template.toMappingConfig() : null;
        return this;
    }

    public LayerReadSpec<T> defaultSourceSrid(Integer defaultSourceSrid) {
        this.defaultSourceSrid = defaultSourceSrid;
        return this;
    }

    public LayerReadSpec<T> targetSrid(Integer targetSrid) {
        this.targetSrid = targetSrid;
        return this;
    }

    public LayerReadSpec<T> cqlFilter(String cqlFilter) {
        this.cqlFilter = cqlFilter;
        return this;
    }

    public LayerReadSpec<T> bboxFilter(BBoxFilter bboxFilter) {
        this.bboxFilter = bboxFilter;
        return this;
    }

    public LayerReadSpec<T> charset(Charset charset) {
        this.charset = charset;
        return this;
    }

    public LayerReadSpec<T> batchSize(int batchSize) {
        this.batchSize = batchSize;
        return this;
    }

    public LayerReadSpec<T> consumer(BatchConsumer<T> consumer) {
        this.consumer = consumer;
        return this;
    }

    public String getLayerName() {
        return layerName;
    }

    public Class<T> getTargetType() {
        return targetType;
    }

    public MappingConfig getMappingConfig() {
        return mappingConfig;
    }

    public Integer getDefaultSourceSrid() {
        return defaultSourceSrid;
    }

    public Integer getTargetSrid() {
        return targetSrid;
    }

    public GisReadFilter getFilter() {
        return new GisReadFilter(cqlFilter, bboxFilter);
    }

    public Charset getCharset() {
        return charset;
    }

    public Integer getBatchSize() {
        return batchSize;
    }

    public BatchConsumer<T> getConsumer() {
        return consumer;
    }
}
