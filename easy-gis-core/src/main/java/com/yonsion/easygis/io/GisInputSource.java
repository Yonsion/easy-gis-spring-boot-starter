package com.yonsion.easygis.io;

import com.yonsion.easygis.model.GisFormat;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Path;
import java.util.Optional;

/**
 * GIS 输入源抽象（统一适配 Path、File、InputStream、byte[]、URL、MultipartFile）。
 */
public interface GisInputSource {

    enum SourceType {
        FILE,
        STREAM,
        BYTES,
        URL,
        MULTIPART
    }

    String name();

    SourceType sourceType();

    default GisFormat formatHint() {
        return GisFormat.AUTO;
    }

    /**
     * 若输入源已在本地磁盘，则返回其本地路径以避免额外拷贝。
     */
    default Optional<Path> localPath() {
        return Optional.empty();
    }

    /**
     * 若输入源来自远程 URL，则返回对应的 URI。
     */
    default Optional<URI> sourceUri() {
        return Optional.empty();
    }

    /**
     * 返回已知内容字节数，未知时返回 -1。
     */
    default long contentLength() {
        return -1L;
    }

    InputStream openStream() throws IOException;
}
