package com.yonsion.easygis.security;

import com.yonsion.easygis.exception.GisSecurityException;

import java.io.IOException;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

/**
 * 临时目录磁盘配额与最小可用磁盘空间防护拦截器（默认关闭）。
 */
public class DiskQuotaSecurityInterceptor implements SecurityInterceptor {

    private final SecurityProperties properties;

    public DiskQuotaSecurityInterceptor(SecurityProperties properties) {
        this.properties = properties;
    }

    @Override
    public int order() {
        return -70;
    }

    @Override
    public void validateDiskQuota(Path tempRootDir, long estimatedNeededBytes) {
        if (!properties.isDiskQuotaEnabled() || tempRootDir == null) {
            return;
        }
        try {
            Files.createDirectories(tempRootDir);
            FileStore store = Files.getFileStore(tempRootDir);
            long usable = store.getUsableSpace();
            long requiredFree = properties.getMinFreeDiskBytes() + Math.max(0L, estimatedNeededBytes);
            if (properties.getMinFreeDiskBytes() > 0 && usable < requiredFree) {
                throw new GisSecurityException("SECURITY_DISK_FREE",
                        "Insufficient free disk space: usable=" + usable + ", required=" + requiredFree);
            }
            if (properties.getMaxTempDirBytes() > 0) {
                long used = directorySize(tempRootDir);
                if (used + Math.max(0L, estimatedNeededBytes) > properties.getMaxTempDirBytes()) {
                    throw new GisSecurityException("SECURITY_DISK_QUOTA",
                            "Temp directory quota exceeded: used=" + used + ", max=" + properties.getMaxTempDirBytes());
                }
            }
        } catch (GisSecurityException e) {
            throw e;
        } catch (IOException e) {
            throw new GisSecurityException("SECURITY_DISK_CHECK", "Failed to check disk quota on " + tempRootDir, e);
        }
    }

    private long directorySize(Path root) throws IOException {
        AtomicLong total = new AtomicLong(0L);
        try (Stream<Path> walk = Files.walk(root)) {
            walk.filter(Files::isRegularFile).forEach(p -> {
                try {
                    total.addAndGet(Files.size(p));
                } catch (IOException ignored) {
                }
            });
        }
        return total.get();
    }
}
