package com.yonsion.easygis;

import com.yonsion.easygis.driver.DriverOptions;
import com.yonsion.easygis.engine.CancellationToken;
import com.yonsion.easygis.engine.EasyGisEngine;
import com.yonsion.easygis.engine.GisWriter;
import com.yonsion.easygis.engine.ProgressListener;
import com.yonsion.easygis.io.GisOutputTarget;
import com.yonsion.easygis.model.ErrorStrategy;
import com.yonsion.easygis.model.GisFormat;
import com.yonsion.easygis.model.ShpFieldNameStrategy;

import java.nio.charset.Charset;

/**
 * 多图层导出构建器（对标 EasyExcel 多 Sheet 写入），通过 {@link #build()} 创建可连续写入多图层的 {@link GisWriter}。
 */
public final class MultiLayerGisWriteBuilder {

    private final EasyGisEngine engine;
    private final GisOutputTarget target;

    private GisFormat format = GisFormat.AUTO;
    private Charset charset;
    private ShpFieldNameStrategy shpFieldNameStrategy;
    private ErrorStrategy errorStrategy;
    private int maxErrorCollect;
    private ProgressListener progressListener;
    private CancellationToken cancellationToken;

    public MultiLayerGisWriteBuilder(EasyGisEngine engine, GisOutputTarget target) {
        this.engine = engine;
        this.target = target;
        this.errorStrategy = engine.getDefaultWriteErrorStrategy();
        this.maxErrorCollect = engine.getDefaultMaxErrorCollect();
    }

    public MultiLayerGisWriteBuilder format(GisFormat format) {
        this.format = format != null ? format : GisFormat.AUTO;
        return this;
    }

    public MultiLayerGisWriteBuilder charset(Charset charset) {
        this.charset = charset;
        return this;
    }

    public MultiLayerGisWriteBuilder shpFieldNameStrategy(ShpFieldNameStrategy strategy) {
        this.shpFieldNameStrategy = strategy;
        return this;
    }

    public MultiLayerGisWriteBuilder errorStrategy(ErrorStrategy errorStrategy) {
        this.errorStrategy = errorStrategy;
        return this;
    }

    public MultiLayerGisWriteBuilder maxErrorCollect(int maxErrorCollect) {
        this.maxErrorCollect = Math.max(0, maxErrorCollect);
        return this;
    }

    public MultiLayerGisWriteBuilder progressListener(ProgressListener progressListener) {
        this.progressListener = progressListener;
        return this;
    }

    public MultiLayerGisWriteBuilder cancellationToken(CancellationToken cancellationToken) {
        this.cancellationToken = cancellationToken;
        return this;
    }

    public GisWriter build() {
        DriverOptions base = engine.getDefaultDriverOptions();
        DriverOptions opts = DriverOptions.builder()
                .charset(charset != null ? charset : base.getCharset())
                .gdalBinDir(base.getGdalBinDir())
                .ogrinfoPath(base.getOgrinfoPath())
                .ogr2ogrPath(base.getOgr2ogrPath())
                .commandTimeout(base.getCommandTimeout())
                .shpFieldNameStrategy(shpFieldNameStrategy != null ? shpFieldNameStrategy : base.getShpFieldNameStrategy())
                .mdbExperimentalWriteEnabled(base.isMdbExperimentalWriteEnabled())
                .build();
        return engine.openWriter(format, target, opts, errorStrategy, maxErrorCollect, progressListener, cancellationToken);
    }
}
