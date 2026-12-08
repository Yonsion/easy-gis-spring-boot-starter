package com.yonsion.easygis;

import com.yonsion.easygis.driver.DriverOptions;
import com.yonsion.easygis.engine.BatchSupplier;
import com.yonsion.easygis.engine.CancellationToken;
import com.yonsion.easygis.engine.EasyGisEngine;
import com.yonsion.easygis.engine.GisWriter;
import com.yonsion.easygis.engine.ProgressListener;
import com.yonsion.easygis.engine.WriteLayerSpec;
import com.yonsion.easygis.io.GisOutputTarget;
import com.yonsion.easygis.mapping.MappingConfig;
import com.yonsion.easygis.mapping.MappingTemplate;
import com.yonsion.easygis.model.ErrorStrategy;
import com.yonsion.easygis.model.GisFormat;
import com.yonsion.easygis.model.ShpFieldNameStrategy;
import com.yonsion.easygis.model.WriteResult;
import org.locationtech.jts.geom.Geometry;

import java.nio.charset.Charset;
import java.util.stream.Stream;

/**
 * EasyExcel 风格单图层链式 GIS 导出构建器，支持 {@link Iterable}、{@link Stream} 与分页拉取 {@link BatchSupplier}。
 */
public final class GisWriteBuilder<T> {

    private final EasyGisEngine engine;
    private final GisOutputTarget target;
    private final Class<T> sourceType;

    private GisFormat format = GisFormat.AUTO;
    private String layerName;
    private MappingConfig mappingConfig;
    private Integer sourceSrid;
    private Integer targetSrid;
    private Charset charset;
    private Class<? extends Geometry> geometryType;
    private ShpFieldNameStrategy shpFieldNameStrategy;
    private ErrorStrategy errorStrategy;
    private int maxErrorCollect;
    private ProgressListener progressListener;
    private CancellationToken cancellationToken;

    public GisWriteBuilder(EasyGisEngine engine, GisOutputTarget target, Class<T> sourceType) {
        this.engine = engine;
        this.target = target;
        this.sourceType = sourceType;
        this.errorStrategy = engine.getDefaultWriteErrorStrategy();
        this.maxErrorCollect = engine.getDefaultMaxErrorCollect();
    }

    public GisWriteBuilder<T> format(GisFormat format) {
        this.format = format != null ? format : GisFormat.AUTO;
        return this;
    }

    public GisWriteBuilder<T> layer(String layerName) {
        this.layerName = layerName;
        return this;
    }

    public GisWriteBuilder<T> mappingConfig(MappingConfig mappingConfig) {
        this.mappingConfig = mappingConfig;
        return this;
    }

    public GisWriteBuilder<T> mappingTemplate(MappingTemplate template) {
        this.mappingConfig = template != null ? template.toMappingConfig() : null;
        return this;
    }

    public GisWriteBuilder<T> sourceSrid(Integer sourceSrid) {
        this.sourceSrid = sourceSrid;
        return this;
    }

    public GisWriteBuilder<T> targetSrid(Integer targetSrid) {
        this.targetSrid = targetSrid;
        return this;
    }

    public GisWriteBuilder<T> charset(Charset charset) {
        this.charset = charset;
        return this;
    }

    public GisWriteBuilder<T> geometryType(Class<? extends Geometry> geometryType) {
        this.geometryType = geometryType;
        return this;
    }

    public GisWriteBuilder<T> shpFieldNameStrategy(ShpFieldNameStrategy strategy) {
        this.shpFieldNameStrategy = strategy;
        return this;
    }

    public GisWriteBuilder<T> errorStrategy(ErrorStrategy errorStrategy) {
        this.errorStrategy = errorStrategy;
        return this;
    }

    public GisWriteBuilder<T> maxErrorCollect(int maxErrorCollect) {
        this.maxErrorCollect = Math.max(0, maxErrorCollect);
        return this;
    }

    public GisWriteBuilder<T> progressListener(ProgressListener progressListener) {
        this.progressListener = progressListener;
        return this;
    }

    public GisWriteBuilder<T> cancellationToken(CancellationToken cancellationToken) {
        this.cancellationToken = cancellationToken;
        return this;
    }

    public WriteResult doWrite(Iterable<T> data) {
        try (GisWriter writer = openWriter()) {
            writer.write(buildLayerSpec(), data);
            return writer.finish();
        }
    }

    public WriteResult doWrite(Stream<T> stream) {
        try (Stream<T> managedStream = stream; GisWriter writer = openWriter()) {
            writer.write(buildLayerSpec(), managedStream);
            return writer.finish();
        }
    }

    public WriteResult doWrite(BatchSupplier<T> supplier) {
        try (GisWriter writer = openWriter()) {
            writer.write(buildLayerSpec(), supplier);
            return writer.finish();
        }
    }

    private GisWriter openWriter() {
        DriverOptions opts = buildDriverOptions();
        return engine.openWriter(format, target, opts, errorStrategy, maxErrorCollect, progressListener, cancellationToken);
    }

    private WriteLayerSpec<T> buildLayerSpec() {
        return WriteLayerSpec.of(layerName, sourceType)
                .mappingConfig(mappingConfig)
                .sourceSrid(sourceSrid)
                .targetSrid(targetSrid)
                .charset(charset)
                .geometryType(geometryType);
    }

    private DriverOptions buildDriverOptions() {
        DriverOptions base = engine.getDefaultDriverOptions();
        return DriverOptions.builder()
                .charset(charset != null ? charset : base.getCharset())
                .gdalBinDir(base.getGdalBinDir())
                .ogrinfoPath(base.getOgrinfoPath())
                .ogr2ogrPath(base.getOgr2ogrPath())
                .commandTimeout(base.getCommandTimeout())
                .shpFieldNameStrategy(shpFieldNameStrategy != null ? shpFieldNameStrategy : base.getShpFieldNameStrategy())
                .mdbExperimentalWriteEnabled(base.isMdbExperimentalWriteEnabled())
                .build();
    }
}
