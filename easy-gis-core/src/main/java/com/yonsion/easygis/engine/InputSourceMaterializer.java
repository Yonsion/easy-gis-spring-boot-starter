package com.yonsion.easygis.engine;

import com.yonsion.easygis.exception.EasyGisException;
import com.yonsion.easygis.io.FormatDetector;
import com.yonsion.easygis.io.GisInputSource;
import com.yonsion.easygis.io.TempWorkspace;
import com.yonsion.easygis.io.TempWorkspaceManager;
import com.yonsion.easygis.io.ZipUtils;
import com.yonsion.easygis.model.GisFormat;
import com.yonsion.easygis.security.SecurityInterceptorChain;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * 负责将任意 {@link GisInputSource} 经由安全拦截器与隔离临时工作空间物化为本地可读取路径，并完成格式自动探测。
 */
public final class InputSourceMaterializer {

    private InputSourceMaterializer() {
    }

    public static MaterializedSource materialize(GisInputSource source,
                                                 GisFormat explicitFormat,
                                                 TempWorkspaceManager workspaceManager,
                                                 SecurityInterceptorChain securityChain) {
        if (source == null) {
            throw new EasyGisException("输入源 GisInputSource 不能为空");
        }
        if (securityChain != null) {
            securityChain.validateInputSource(source);
        }

        GisFormat hint = (explicitFormat != null && explicitFormat != GisFormat.AUTO)
                ? explicitFormat : source.formatHint();

        // 若为本地非 Zip 路径（如 .shp / .gpkg / .geojson / .mdb / .gdb 目录），可直接零拷贝读取
        if (source.localPath().isPresent()) {
            Path local = source.localPath().get();
            if (!Files.exists(local)) {
                throw new EasyGisException("输入路径不存在: " + local);
            }
            if (!ZipUtils.isZipFile(local)) {
                GisFormat format = FormatDetector.detect(local, hint);
                Path target = FormatDetector.resolvePrimaryTarget(local, format);
                return new MaterializedSource(format, target, null);
            }
        }

        // 需要落盘或解压时创建隔离 UUID 临时工作空间
        long estimatedSize = Math.max(0L, source.contentLength());
        TempWorkspace workspace = workspaceManager.createWorkspace("read", securityChain, estimatedSize);
        try {
            Path stagedFile;
            if (source.localPath().isPresent()) {
                stagedFile = source.localPath().get();
            } else {
                String safeName = sanitizeName(source.name());
                stagedFile = workspace.resolve(safeName);
                try (InputStream in = source.openStream()) {
                    Files.copy(in, stagedFile, StandardCopyOption.REPLACE_EXISTING);
                }
            }

            Path effectivePath = stagedFile;
            if (ZipUtils.isZipFile(stagedFile)) {
                Path unpackDir = workspace.createSubDirectory("unpacked");
                ZipUtils.unzip(stagedFile, unpackDir, securityChain);
                effectivePath = unpackDir;
            }

            GisFormat format = FormatDetector.detect(effectivePath, hint);
            Path primaryTarget = FormatDetector.resolvePrimaryTarget(effectivePath, format);
            return new MaterializedSource(format, primaryTarget, workspace);
        } catch (IOException e) {
            workspace.close();
            throw new EasyGisException("物化或解压输入源失败: " + source.name() + " -> " + e.getMessage(), e);
        } catch (Throwable t) {
            workspace.close();
            throw t;
        }
    }

    private static String sanitizeName(String name) {
        if (name == null || name.isBlank()) {
            return "input.bin";
        }
        String base = Path.of(name).getFileName().toString();
        return base.replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    /**
     * 物化结果封装，关闭时自动清理临时工作空间。
     */
    public record MaterializedSource(
            GisFormat format,
            Path resolvedPath,
            TempWorkspace workspace
    ) implements AutoCloseable {
        @Override
        public void close() {
            if (workspace != null) {
                workspace.close();
            }
        }
    }
}
