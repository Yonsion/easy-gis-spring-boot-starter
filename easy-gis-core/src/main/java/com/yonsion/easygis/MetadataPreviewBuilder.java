package com.yonsion.easygis;

import com.yonsion.easygis.driver.DriverOptions;
import com.yonsion.easygis.engine.EasyGisEngine;
import com.yonsion.easygis.io.GisInputSource;
import com.yonsion.easygis.model.GisDatasetMetadata;
import com.yonsion.easygis.model.GisFormat;

import java.nio.charset.Charset;

/**
 * 元数据预览链式构建器（用于前端“上传 -> 预览字段 -> 拖拽绑定 -> 导入”动态映射 UI）。
 */
public final class MetadataPreviewBuilder {

    private final EasyGisEngine engine;
    private final GisInputSource source;
    private GisFormat format = GisFormat.AUTO;
    private Charset charset;

    public MetadataPreviewBuilder(EasyGisEngine engine, GisInputSource source) {
        this.engine = engine;
        this.source = source;
    }

    public MetadataPreviewBuilder format(GisFormat format) {
        this.format = format != null ? format : GisFormat.AUTO;
        return this;
    }

    public MetadataPreviewBuilder charset(Charset charset) {
        this.charset = charset;
        return this;
    }

    /**
     * 执行元数据探测，返回图层列表、字段 Schema、要素总数、空间范围与坐标系信息。
     */
    public GisDatasetMetadata preview() {
        DriverOptions base = engine.getDefaultDriverOptions();
        DriverOptions effective = charset != null
                ? DriverOptions.builder()
                .charset(charset)
                .gdalBinDir(base.getGdalBinDir())
                .ogrinfoPath(base.getOgrinfoPath())
                .ogr2ogrPath(base.getOgr2ogrPath())
                .commandTimeout(base.getCommandTimeout())
                .shpFieldNameStrategy(base.getShpFieldNameStrategy())
                .mdbExperimentalWriteEnabled(base.isMdbExperimentalWriteEnabled())
                .build()
                : base;
        return engine.getReadExecutor().previewMetadata(source, format, effective);
    }
}
