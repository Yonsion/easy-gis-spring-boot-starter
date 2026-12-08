package com.yonsion.easygis.io;

import com.yonsion.easygis.exception.EasyGisException;
import com.yonsion.easygis.security.SecurityInterceptorChain;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * 统一临时根目录与任务隔离工作空间管理器，提供超期孤儿目录兜底清扫能力。
 */
public class TempWorkspaceManager {

    private static final Logger log = LoggerFactory.getLogger(TempWorkspaceManager.class);

    private final Path rootDir;

    public TempWorkspaceManager(Path rootDir) {
        this.rootDir = rootDir != null
                ? rootDir.toAbsolutePath().normalize()
                : Path.of(System.getProperty("java.io.tmpdir"), "easy-gis").toAbsolutePath().normalize();
    }

    public static TempWorkspaceManager defaultManager() {
        return new TempWorkspaceManager(null);
    }

    public Path getRootDir() {
        return rootDir;
    }

    public TempWorkspace createWorkspace(String prefix,
                                         SecurityInterceptorChain securityChain,
                                         long estimatedNeededBytes) {
        if (securityChain != null) {
            securityChain.validateDiskQuota(rootDir, estimatedNeededBytes);
        }
        try {
            Files.createDirectories(rootDir);
            String safePrefix = (prefix == null || prefix.isBlank()) ? "task" : prefix.replaceAll("[^a-zA-Z0-9_-]", "_");
            Path taskDir = rootDir.resolve(safePrefix + "-" + UUID.randomUUID());
            Files.createDirectories(taskDir);
            return new TempWorkspace(taskDir);
        } catch (IOException e) {
            throw new EasyGisException("Failed to create temporary workspace under " + rootDir, e);
        }
    }

    /**
     * 清理超过指定存活时间 {@code maxAge} 的孤儿临时工作目录。
     *
     * @return 清理的目录数量
     */
    public int cleanupExpired(Duration maxAge) {
        if (maxAge == null || maxAge.isNegative() || !Files.exists(rootDir)) {
            return 0;
        }
        Instant cutoff = Instant.now().minus(maxAge);
        int cleaned = 0;
        try (Stream<Path> children = Files.list(rootDir)) {
            for (Path child : children.toList()) {
                try {
                    FileTime lastModified = Files.getLastModifiedTime(child);
                    if (lastModified.toInstant().isBefore(cutoff)) {
                        TempWorkspace.deleteRecursively(child);
                        cleaned++;
                    }
                } catch (IOException e) {
                    log.debug("Skipping orphan cleanup for {}: {}", child, e.getMessage());
                }
            }
        } catch (IOException e) {
            log.warn("Failed to scan temp workspace root {} for cleanup: {}", rootDir, e.getMessage());
        }
        if (cleaned > 0) {
            log.info("Cleaned {} expired EasyGIS temp workspace(s) under {}", cleaned, rootDir);
        }
        return cleaned;
    }
}
