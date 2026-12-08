package com.yonsion.easygis;

import com.yonsion.easygis.engine.BatchConsumer;
import com.yonsion.easygis.engine.CancellationToken;
import com.yonsion.easygis.engine.EasyGisEngine;
import com.yonsion.easygis.engine.LayerReadSpec;
import com.yonsion.easygis.engine.ProgressListener;
import com.yonsion.easygis.filter.BBoxFilter;
import com.yonsion.easygis.io.GisInputSource;
import com.yonsion.easygis.mapping.MappingConfig;
import com.yonsion.easygis.mapping.MappingTemplate;
import com.yonsion.easygis.model.ErrorStrategy;
import com.yonsion.easygis.model.GisFormat;
import com.yonsion.easygis.model.ReadResult;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * EasyExcel 风格链式 GIS 导入构建器。
 * 同时支持单图层、多图层共享映射、以及按图层名独立配置（{@link #addLayer(LayerReadSpec)}）三种模式。
 */
public final class GisReadBuilder<T> {

    private final EasyGisEngine engine;
    private final GisInputSource source;
    private final Class<T> targetType;

    private GisFormat format = GisFormat.AUTO;
    private final List<String> layerNames = new ArrayList<>();
    private final List<LayerReadSpec<?>> explicitLayerSpecs = new ArrayList<>();
    private MappingConfig mappingConfig;
    private Integer defaultSourceSrid;
    private Integer targetSrid;
    private String cqlFilter;
    private BBoxFilter bboxFilter;
    private Charset charset;
    private int batchSize;
    private boolean readAllMode = false;
    private ErrorStrategy errorStrategy;
    private int maxErrorCollect;
    private ProgressListener progressListener;
    private CancellationToken cancellationToken;

    public GisReadBuilder(EasyGisEngine engine, GisInputSource source, Class<T> targetType) {
        this.engine = engine;
        this.source = source;
        this.targetType = targetType;
        this.batchSize = engine.getDefaultBatchSize();
        this.errorStrategy = engine.getDefaultReadErrorStrategy();
        this.maxErrorCollect = engine.getDefaultMaxErrorCollect();
    }

    public GisReadBuilder<T> format(GisFormat format) {
        this.format = format != null ? format : GisFormat.AUTO;
        return this;
    }

    public GisReadBuilder<T> layer(String layerName) {
        if (layerName != null && !layerName.isBlank()) {
            this.layerNames.add(layerName);
        }
        return this;
    }

    public GisReadBuilder<T> layers(String... names) {
        if (names != null) {
            this.layerNames.addAll(Arrays.asList(names));
        }
        return this;
    }

    /**
     * 为多图层读取注册按图层名独立配置的 {@link LayerReadSpec}（支持独立目标类型、映射、过滤与消费者）。
     */
    public GisReadBuilder<T> addLayer(LayerReadSpec<?> layerSpec) {
        if (layerSpec != null) {
            this.explicitLayerSpecs.add(layerSpec);
        }
        return this;
    }

    public GisReadBuilder<T> mappingConfig(MappingConfig mappingConfig) {
        this.mappingConfig = mappingConfig;
        return this;
    }

    public GisReadBuilder<T> mappingTemplate(MappingTemplate template) {
        this.mappingConfig = template != null ? template.toMappingConfig() : null;
        return this;
    }

    public GisReadBuilder<T> defaultSourceSrid(Integer defaultSourceSrid) {
        this.defaultSourceSrid = defaultSourceSrid;
        return this;
    }

    public GisReadBuilder<T> targetSrid(Integer targetSrid) {
        this.targetSrid = targetSrid;
        return this;
    }

    public GisReadBuilder<T> cqlFilter(String cqlFilter) {
        this.cqlFilter = cqlFilter;
        return this;
    }

    public GisReadBuilder<T> bboxFilter(BBoxFilter bboxFilter) {
        this.bboxFilter = bboxFilter;
        return this;
    }

    public GisReadBuilder<T> charset(Charset charset) {
        this.charset = charset;
        return this;
    }

    public GisReadBuilder<T> batchSize(int batchSize) {
        this.batchSize = Math.max(1, batchSize);
        this.readAllMode = false;
        return this;
    }

    /**
     * 切换为一次全量读取模式（所有要素收集完毕后作为单批吐出）。
     */
    public GisReadBuilder<T> readAll() {
        this.readAllMode = true;
        return this;
    }

    public GisReadBuilder<T> errorStrategy(ErrorStrategy errorStrategy) {
        this.errorStrategy = errorStrategy;
        return this;
    }

    public GisReadBuilder<T> maxErrorCollect(int maxErrorCollect) {
        this.maxErrorCollect = Math.max(0, maxErrorCollect);
        return this;
    }

    public GisReadBuilder<T> progressListener(ProgressListener progressListener) {
        this.progressListener = progressListener;
        return this;
    }

    public GisReadBuilder<T> cancellationToken(CancellationToken cancellationToken) {
        this.cancellationToken = cancellationToken;
        return this;
    }

    /**
     * 执行流式分批导入（若已通过 {@link #addLayer(LayerReadSpec)} 指定各层独立消费者，也可直接调用无参 {@link #doRead()}）。
     */
    public ReadResult doRead(BatchConsumer<T> consumer) {
        List<LayerReadSpec<?>> specs = buildSpecs(consumer);
        return engine.getReadExecutor().execute(
                source,
                format,
                specs,
                batchSize,
                readAllMode,
                errorStrategy,
                maxErrorCollect,
                engine.getDefaultSourceSrid(),
                engine.getDefaultDriverOptions(),
                progressListener,
                cancellationToken
        );
    }

    /**
     * 当所有图层均通过 {@link #addLayer(LayerReadSpec)} 自带消费者时，直接启动多图层导入。
     */
    public ReadResult doRead() {
        return doRead(null);
    }

    /**
     * 便捷全量同步读取方法：直接返回所有已映射的 POJO / Map 列表。
     */
    public List<T> doReadSync() {
        List<T> all = new ArrayList<>();
        readAll();
        doRead(batch -> all.addAll(batch.records()));
        return all;
    }

    private List<LayerReadSpec<?>> buildSpecs(BatchConsumer<T> consumer) {
        if (!explicitLayerSpecs.isEmpty()) {
            return explicitLayerSpecs;
        }
        List<LayerReadSpec<?>> specs = new ArrayList<>();
        if (layerNames.isEmpty()) {
            specs.add(createSharedSpec(null, consumer));
        } else {
            for (String ln : layerNames) {
                specs.add(createSharedSpec(ln, consumer));
            }
        }
        return specs;
    }

    private LayerReadSpec<T> createSharedSpec(String layerName, BatchConsumer<T> consumer) {
        LayerReadSpec<T> spec = LayerReadSpec.of(layerName, targetType)
                .mappingConfig(mappingConfig)
                .defaultSourceSrid(defaultSourceSrid)
                .targetSrid(targetSrid)
                .cqlFilter(cqlFilter)
                .bboxFilter(bboxFilter)
                .charset(charset)
                .consumer(consumer);
        if (!readAllMode && batchSize > 0) {
            spec.batchSize(batchSize);
        }
        return spec;
    }
}
