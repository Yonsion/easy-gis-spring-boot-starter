package com.yonsion.easygis.security;

import com.yonsion.easygis.io.GisInputSource;

import java.net.URI;
import java.nio.file.Path;

/**
 * 可插拔安全防线拦截器 SPI。所有内置实现均默认关闭，宿主可通过配置按需开启或注入自定义 Spring Bean 覆盖。
 */
public interface SecurityInterceptor {

    default int order() {
        return 0;
    }

    default void validateInputSource(GisInputSource source) {
    }

    default void validateUrl(URI uri) {
    }

    default void validateZipEntry(String entryName,
                                  long compressedSize,
                                  long uncompressedSize,
                                  long cumulativeUncompressedSize,
                                  int entryCount,
                                  Path targetDir,
                                  Path resolvedPath) {
    }

    default void validateDiskQuota(Path tempRootDir, long estimatedNeededBytes) {
    }
}
