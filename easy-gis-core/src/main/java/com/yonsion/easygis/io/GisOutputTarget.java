package com.yonsion.easygis.io;

import java.io.OutputStream;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;

/**
 * GIS 导出目标抽象：支持本地 Path（单文件、目录或 .zip）或 OutputStream。
 */
public final class GisOutputTarget {

    private final Path outputPath;
    private final OutputStream outputStream;

    private GisOutputTarget(Path outputPath, OutputStream outputStream) {
        this.outputPath = outputPath;
        this.outputStream = outputStream;
    }

    public static GisOutputTarget toPath(Path path) {
        Objects.requireNonNull(path, "output path must not be null");
        return new GisOutputTarget(path.toAbsolutePath().normalize(), null);
    }

    public static GisOutputTarget toOutputStream(OutputStream outputStream) {
        Objects.requireNonNull(outputStream, "outputStream must not be null");
        return new GisOutputTarget(null, outputStream);
    }

    public boolean isStream() {
        return outputStream != null;
    }

    public boolean isPath() {
        return outputPath != null;
    }

    public Optional<Path> path() {
        return Optional.ofNullable(outputPath);
    }

    public Optional<OutputStream> outputStream() {
        return Optional.ofNullable(outputStream);
    }

    public boolean isZipPath() {
        return outputPath != null && outputPath.getFileName() != null
                && outputPath.getFileName().toString().toLowerCase().endsWith(".zip");
    }
}
