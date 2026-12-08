package com.yonsion.easygis.io;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

/**
 * 每次任务隔离的 UUID 临时工作目录，在 {@link #close()} 时自动递归清理。
 */
public final class TempWorkspace implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(TempWorkspace.class);

    private final Path directory;
    private volatile boolean closed;

    public TempWorkspace(Path directory) {
        this.directory = directory;
    }

    public Path directory() {
        return directory;
    }

    public Path resolve(String child) {
        return directory.resolve(child);
    }

    public Path createSubDirectory(String name) throws IOException {
        Path sub = directory.resolve(name);
        Files.createDirectories(sub);
        return sub;
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        deleteRecursively(directory);
    }

    public static void deleteRecursively(Path root) {
        if (root == null || !Files.exists(root)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(root)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException e) {
                    log.debug("Failed to delete temporary path {}: {}", path, e.getMessage());
                }
            });
        } catch (IOException e) {
            log.warn("Failed to clean up temporary workspace {}: {}", root, e.getMessage());
        }
    }
}
