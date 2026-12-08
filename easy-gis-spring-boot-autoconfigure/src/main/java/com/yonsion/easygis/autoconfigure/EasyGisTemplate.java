package com.yonsion.easygis.autoconfigure;

import com.yonsion.easygis.GisReadBuilder;
import com.yonsion.easygis.GisWriteBuilder;
import com.yonsion.easygis.MetadataPreviewBuilder;
import com.yonsion.easygis.MultiLayerGisWriteBuilder;
import com.yonsion.easygis.engine.EasyGisEngine;
import com.yonsion.easygis.io.GisInputSource;
import com.yonsion.easygis.io.GisInputSources;
import com.yonsion.easygis.io.GisOutputTarget;

import java.io.File;
import java.io.OutputStream;
import java.nio.file.Path;
import java.util.Map;

/**
 * Spring 容器托管的 EasyGIS 操作模板，自动汇聚并生效容器中所有的自定义 SPI Bean
 * （{@code FieldConverter} / {@code GisDataReader} / {@code GisDataWriter} / {@code CrsTransformer} / {@code SecurityInterceptor}）。
 */
public class EasyGisTemplate {

    private final EasyGisEngine engine;

    public EasyGisTemplate(EasyGisEngine engine) {
        this.engine = engine;
    }

    public EasyGisEngine getEngine() {
        return engine;
    }

    public MetadataPreviewBuilder metadata(GisInputSource source) {
        return new MetadataPreviewBuilder(engine, source);
    }

    public MetadataPreviewBuilder metadata(Path path) {
        return metadata(GisInputSources.fromPath(path));
    }

    public <T> GisReadBuilder<T> read(GisInputSource source, Class<T> targetType) {
        return new GisReadBuilder<>(engine, source, targetType);
    }

    public <T> GisReadBuilder<T> read(Path path, Class<T> targetType) {
        return read(GisInputSources.fromPath(path), targetType);
    }

    public <T> GisReadBuilder<T> read(File file, Class<T> targetType) {
        return read(GisInputSources.fromFile(file), targetType);
    }

    @SuppressWarnings("unchecked")
    public GisReadBuilder<Map<String, Object>> readMap(GisInputSource source) {
        return new GisReadBuilder<>(engine, source, (Class<Map<String, Object>>) (Class<?>) Map.class);
    }

    public <T> GisWriteBuilder<T> write(Path outputPath, Class<T> sourceType) {
        return new GisWriteBuilder<>(engine, GisOutputTarget.toPath(outputPath), sourceType);
    }

    public <T> GisWriteBuilder<T> write(OutputStream outputStream, Class<T> sourceType) {
        return new GisWriteBuilder<>(engine, GisOutputTarget.toOutputStream(outputStream), sourceType);
    }

    @SuppressWarnings("unchecked")
    public GisWriteBuilder<Map<String, Object>> writeMap(Path outputPath) {
        return new GisWriteBuilder<>(engine, GisOutputTarget.toPath(outputPath),
                (Class<Map<String, Object>>) (Class<?>) Map.class);
    }

    @SuppressWarnings("unchecked")
    public GisWriteBuilder<Map<String, Object>> writeMap(OutputStream outputStream) {
        return new GisWriteBuilder<>(engine, GisOutputTarget.toOutputStream(outputStream),
                (Class<Map<String, Object>>) (Class<?>) Map.class);
    }

    public MultiLayerGisWriteBuilder write(Path outputPath) {
        return new MultiLayerGisWriteBuilder(engine, GisOutputTarget.toPath(outputPath));
    }

    public MultiLayerGisWriteBuilder write(OutputStream outputStream) {
        return new MultiLayerGisWriteBuilder(engine, GisOutputTarget.toOutputStream(outputStream));
    }
}
