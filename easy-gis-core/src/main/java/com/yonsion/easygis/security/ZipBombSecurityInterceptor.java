package com.yonsion.easygis.security;

import com.yonsion.easygis.exception.GisSecurityException;

import java.nio.file.Path;

/**
 * ZipSlip 路径穿越与 Zip 炸弹（压缩比/解压总体积/条目数）防护拦截器（默认关闭）。
 */
public class ZipBombSecurityInterceptor implements SecurityInterceptor {

    private final SecurityProperties properties;

    public ZipBombSecurityInterceptor(SecurityProperties properties) {
        this.properties = properties;
    }

    @Override
    public int order() {
        return -80;
    }

    @Override
    public void validateZipEntry(String entryName,
                                 long compressedSize,
                                 long uncompressedSize,
                                 long cumulativeUncompressedSize,
                                 int entryCount,
                                 Path targetDir,
                                 Path resolvedPath) {
        if (!properties.isZipGuardEnabled()) {
            return;
        }
        if (targetDir != null && resolvedPath != null) {
            Path normRoot = targetDir.toAbsolutePath().normalize();
            Path normTarget = resolvedPath.toAbsolutePath().normalize();
            if (!normTarget.startsWith(normRoot)) {
                throw new GisSecurityException("SECURITY_ZIP_SLIP",
                        "ZipSlip path traversal detected for entry: " + entryName);
            }
        }
        if (properties.getMaxZipEntryCount() > 0 && entryCount > properties.getMaxZipEntryCount()) {
            throw new GisSecurityException("SECURITY_ZIP_ENTRIES",
                    "Zip entry count " + entryCount + " exceeds maxZipEntryCount " + properties.getMaxZipEntryCount());
        }
        if (properties.getMaxUncompressedSizeBytes() > 0
                && cumulativeUncompressedSize > properties.getMaxUncompressedSizeBytes()) {
            throw new GisSecurityException("SECURITY_ZIP_SIZE",
                    "Cumulative uncompressed size " + cumulativeUncompressedSize
                            + " exceeds maxUncompressedSizeBytes " + properties.getMaxUncompressedSizeBytes());
        }
        if (properties.getMaxCompressionRatio() > 0 && compressedSize > 0 && uncompressedSize > 0) {
            double ratio = (double) uncompressedSize / (double) compressedSize;
            if (ratio > properties.getMaxCompressionRatio()) {
                throw new GisSecurityException("SECURITY_ZIP_RATIO",
                        String.format("Zip entry '%s' compression ratio %.2f exceeds limit %.2f",
                                entryName, ratio, properties.getMaxCompressionRatio()));
            }
        }
    }
}
