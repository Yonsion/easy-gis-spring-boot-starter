package com.yonsion.easygis;

import com.yonsion.easygis.engine.EasyGisEngine;
import com.yonsion.easygis.io.GisInputSource;
import com.yonsion.easygis.io.GisInputSources;
import com.yonsion.easygis.io.GisOutputTarget;

import java.io.File;
import java.io.OutputStream;
import java.nio.file.Path;
import java.util.Map;

/**
 * 对标 EasyExcel 心智的 EasyGIS 静态链式门面（无需 Spring 容器即可独立使用）。
 * 在 Spring Boot 环境下推荐注入 {@code EasyGisTemplate} 以自动装配所有自定义 SPI Bean。
 */
public final class EasyGis {

    private static volatile EasyGisEngine defaultEngine;

    private EasyGis() {
    }

    public static EasyGisEngine defaultEngine() {
        EasyGisEngine engine = defaultEngine;
        if (engine == null) {
            synchronized (EasyGis.class) {
                engine = defaultEngine;
                if (engine == null) {
                    engine = EasyGisEngine.createDefault();
                    defaultEngine = engine;
                }
            }
        }
        return engine;
    }

    public static MetadataPreviewBuilder metadata(GisInputSource source) {
        return new MetadataPreviewBuilder(defaultEngine(), source);
    }

    public static MetadataPreviewBuilder metadata(Path path) {
        return metadata(GisInputSources.fromPath(path));
    }

    public static MetadataPreviewBuilder metadata(File file) {
        return metadata(GisInputSources.fromFile(file));
    }

    public static <T> GisReadBuilder<T> read(GisInputSource source, Class<T> targetType) {
        return new GisReadBuilder<>(defaultEngine(), source, targetType);
    }

    public static <T> GisReadBuilder<T> read(Path path, Class<T> targetType) {
        return read(GisInputSources.fromPath(path), targetType);
    }

    public static <T> GisReadBuilder<T> read(File file, Class<T> targetType) {
        return read(GisInputSources.fromFile(file), targetType);
    }

    @SuppressWarnings("unchecked")
    public static GisReadBuilder<Map<String, Object>> readMap(GisInputSource source) {
        return new GisReadBuilder<>(defaultEngine(), source, (Class<Map<String, Object>>) (Class<?>) Map.class);
    }

    public static GisReadBuilder<Map<String, Object>> readMap(Path path) {
        return readMap(GisInputSources.fromPath(path));
    }

    public static <T> GisWriteBuilder<T> write(Path outputPath, Class<T> sourceType) {
        return new GisWriteBuilder<>(defaultEngine(), GisOutputTarget.toPath(outputPath), sourceType);
    }

    public static <T> GisWriteBuilder<T> write(File outputFile, Class<T> sourceType) {
        return write(outputFile.toPath(), sourceType);
    }

    public static <T> GisWriteBuilder<T> write(OutputStream outputStream, Class<T> sourceType) {
        return new GisWriteBuilder<>(defaultEngine(), GisOutputTarget.toOutputStream(outputStream), sourceType);
    }

    @SuppressWarnings("unchecked")
    public static GisWriteBuilder<Map<String, Object>> writeMap(Path outputPath) {
        return new GisWriteBuilder<>(defaultEngine(), GisOutputTarget.toPath(outputPath),
                (Class<Map<String, Object>>) (Class<?>) Map.class);
    }

    @SuppressWarnings("unchecked")
    public static GisWriteBuilder<Map<String, Object>> writeMap(OutputStream outputStream) {
        return new GisWriteBuilder<>(defaultEngine(), GisOutputTarget.toOutputStream(outputStream),
                (Class<Map<String, Object>>) (Class<?>) Map.class);
    }

    /**
     * 多图层导出入口（输出到 Path，支持 .gdb / .gpkg / .mdb / .zip / 目录）。
     */
    public static MultiLayerGisWriteBuilder write(Path outputPath) {
        return new MultiLayerGisWriteBuilder(defaultEngine(), GisOutputTarget.toPath(outputPath));
    }

    /**
     * 多图层导出入口（输出到 OutputStream，多文件格式自动打 Zip）。
     */
    public static MultiLayerGisWriteBuilder write(OutputStream outputStream) {
        return new MultiLayerGisWriteBuilder(defaultEngine(), GisOutputTarget.toOutputStream(outputStream));
    }
}
