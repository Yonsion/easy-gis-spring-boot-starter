package com.yonsion.easygis.io;

import com.yonsion.easygis.exception.EasyGisException;
import com.yonsion.easygis.model.GisFormat;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.net.URLConnection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;

/**
 * 创建 {@link GisInputSource} 的工厂类（零 spring-web 依赖）。
 */
public final class GisInputSources {

    private static final int DEFAULT_URL_CONNECT_TIMEOUT_MS = 15_000;
    private static final int DEFAULT_URL_READ_TIMEOUT_MS = 60_000;

    private GisInputSources() {
    }

    public static GisInputSource fromPath(Path path) {
        return fromPath(path, GisFormat.AUTO);
    }

    public static GisInputSource fromPath(Path path, GisFormat formatHint) {
        Objects.requireNonNull(path, "path must not be null");
        Path normalized = path.toAbsolutePath().normalize();
        return new GisInputSource() {
            @Override
            public String name() {
                Path fileName = normalized.getFileName();
                return fileName != null ? fileName.toString() : normalized.toString();
            }

            @Override
            public SourceType sourceType() {
                return SourceType.FILE;
            }

            @Override
            public GisFormat formatHint() {
                return formatHint != null ? formatHint : GisFormat.AUTO;
            }

            @Override
            public Optional<Path> localPath() {
                return Optional.of(normalized);
            }

            @Override
            public long contentLength() {
                try {
                    return Files.isRegularFile(normalized) ? Files.size(normalized) : -1L;
                } catch (IOException e) {
                    return -1L;
                }
            }

            @Override
            public InputStream openStream() throws IOException {
                return Files.newInputStream(normalized);
            }
        };
    }

    public static GisInputSource fromFile(File file) {
        Objects.requireNonNull(file, "file must not be null");
        return fromPath(file.toPath());
    }

    public static GisInputSource fromBytes(byte[] bytes, String fileName) {
        return fromBytes(bytes, fileName, GisFormat.AUTO);
    }

    public static GisInputSource fromBytes(byte[] bytes, String fileName, GisFormat formatHint) {
        Objects.requireNonNull(bytes, "bytes must not be null");
        String effectiveName = (fileName == null || fileName.isBlank()) ? "input.bin" : fileName;
        return new GisInputSource() {
            @Override
            public String name() {
                return effectiveName;
            }

            @Override
            public SourceType sourceType() {
                return SourceType.BYTES;
            }

            @Override
            public GisFormat formatHint() {
                return formatHint != null ? formatHint : GisFormat.AUTO;
            }

            @Override
            public long contentLength() {
                return bytes.length;
            }

            @Override
            public InputStream openStream() {
                return new ByteArrayInputStream(bytes);
            }
        };
    }

    public static GisInputSource fromInputStream(InputStream inputStream, String fileName) {
        return fromInputStream(inputStream, fileName, GisFormat.AUTO);
    }

    public static GisInputSource fromInputStream(InputStream inputStream, String fileName, GisFormat formatHint) {
        Objects.requireNonNull(inputStream, "inputStream must not be null");
        String effectiveName = (fileName == null || fileName.isBlank()) ? "stream.bin" : fileName;
        return new GisInputSource() {
            @Override
            public String name() {
                return effectiveName;
            }

            @Override
            public SourceType sourceType() {
                return SourceType.STREAM;
            }

            @Override
            public GisFormat formatHint() {
                return formatHint != null ? formatHint : GisFormat.AUTO;
            }

            @Override
            public InputStream openStream() {
                return inputStream;
            }
        };
    }

    public static GisInputSource fromUrl(String url) {
        Objects.requireNonNull(url, "url must not be null");
        try {
            return fromUri(URI.create(url), GisFormat.AUTO);
        } catch (IllegalArgumentException e) {
            throw new EasyGisException("Invalid URL: " + url, e);
        }
    }

    public static GisInputSource fromUrl(URL url) {
        Objects.requireNonNull(url, "url must not be null");
        try {
            return fromUri(url.toURI(), GisFormat.AUTO);
        } catch (Exception e) {
            throw new EasyGisException("Invalid URL: " + url, e);
        }
    }

    public static GisInputSource fromUri(URI uri, GisFormat formatHint) {
        Objects.requireNonNull(uri, "uri must not be null");
        String path = uri.getPath();
        String derivedName = "remote.bin";
        if (path != null && !path.isBlank()) {
            int idx = path.lastIndexOf('/');
            String candidate = idx >= 0 ? path.substring(idx + 1) : path;
            if (!candidate.isBlank()) {
                derivedName = candidate;
            }
        }
        String finalName = derivedName;
        return new GisInputSource() {
            @Override
            public String name() {
                return finalName;
            }

            @Override
            public SourceType sourceType() {
                return SourceType.URL;
            }

            @Override
            public GisFormat formatHint() {
                return formatHint != null ? formatHint : GisFormat.AUTO;
            }

            @Override
            public Optional<URI> sourceUri() {
                return Optional.of(uri);
            }

            @Override
            public InputStream openStream() throws IOException {
                URLConnection connection = uri.toURL().openConnection();
                connection.setConnectTimeout(DEFAULT_URL_CONNECT_TIMEOUT_MS);
                connection.setReadTimeout(DEFAULT_URL_READ_TIMEOUT_MS);
                return connection.getInputStream();
            }
        };
    }
}
