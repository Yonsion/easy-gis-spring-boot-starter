package com.yonsion.easygis.driver.filegdb;

import com.yonsion.easygis.driver.DriverOptions;
import com.yonsion.easygis.driver.GisDataWriter;
import com.yonsion.easygis.driver.GisWriteSession;
import com.yonsion.easygis.driver.LayerWriteSchema;
import com.yonsion.easygis.driver.WriteSessionOptions;
import com.yonsion.easygis.driver.geopackage.GeoPackageDataWriter;
import com.yonsion.easygis.exception.GisDriverException;
import com.yonsion.easygis.io.GisOutputTarget;
import com.yonsion.easygis.io.TempWorkspace;
import com.yonsion.easygis.io.ZipUtils;
import com.yonsion.easygis.model.GisFormat;
import com.yonsion.easygis.model.GisRecord;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.stream.Stream;

/**
 * 基于 GDAL 3.6+ CLI（OpenFileGDB）的 ESRI FileGDB（.gdb）多图层写出驱动：
 * <ul>
 *     <li>单层先通过纯 Java GeoPackage 暂存以无损保留精确字段类型、几何类型、CRS 与空图层</li>
 *     <li>调用 {@code ogr2ogr -f OpenFileGDB} 写入同一 .gdb 容器，后续图层自动使用 {@code -update -append} 追加</li>
 *     <li>输出到 OutputStream 或 .zip 路径时自动打包保留顶层 {@code xxx.gdb/} 目录结构</li>
 * </ul>
 */
public class GdalCliFileGdbDataWriter implements GisDataWriter {

    @Override
    public boolean supports(GisFormat format) {
        return format == GisFormat.FILE_GDB;
    }

    @Override
    public GisWriteSession openSession(Path workDir, WriteSessionOptions options) {
        return new FileGdbWriteSession(workDir, options);
    }

    private static final class FileGdbWriteSession implements GisWriteSession {

        private final Path workDir;
        private final Path gdbContainerParent;
        private final Path stageGdbDir;
        private final WriteSessionOptions options;
        private final GeoPackageDataWriter gpkgStager = new GeoPackageDataWriter();
        private boolean gdbCreated = false;
        private int layerIndex = 0;

        FileGdbWriteSession(Path workDir, WriteSessionOptions options) {
            this.workDir = workDir;
            this.gdbContainerParent = workDir.resolve("gdb-out");
            this.stageGdbDir = gdbContainerParent.resolve("export.gdb");
            this.options = options;
            try {
                Files.createDirectories(gdbContainerParent);
            } catch (IOException e) {
                throw new GisDriverException("创建 FileGDB 暂存目录失败: " + gdbContainerParent, e);
            }
        }

        @Override
        public long writeLayer(LayerWriteSchema schema, Iterator<GisRecord> records) {
            layerIndex++;
            String layerName = (schema.layerName() != null && !schema.layerName().isBlank())
                    ? schema.layerName() : "layer_" + layerIndex;

            Path layerWorkDir = workDir.resolve("gdb-stage-layer-" + layerIndex);
            Path stageGpkg = layerWorkDir.resolve(layerName + ".gpkg");
            long count;
            try {
                Files.createDirectories(layerWorkDir);
                WriteSessionOptions gpkgOpts = new WriteSessionOptions(
                        GisFormat.GEO_PACKAGE, options.driverOptions(), options.crsTransformer());
                try (GisWriteSession gpkgSession = gpkgStager.openSession(layerWorkDir, gpkgOpts)) {
                    count = gpkgSession.writeLayer(schema, records);
                    gpkgSession.finish(GisOutputTarget.toPath(stageGpkg));
                }

                DriverOptions driverOpts = options.driverOptions() != null ? options.driverOptions() : DriverOptions.defaults();
                String ogr2ogr = GdalCliSupport.resolveExecutable(driverOpts.getOgr2ogrPath(), driverOpts);

                List<String> cmd = new ArrayList<>();
                cmd.add(ogr2ogr);
                if (gdbCreated) {
                    cmd.add("-update");
                    cmd.add("-append");
                } else {
                    cmd.add("-f");
                    cmd.add("OpenFileGDB");
                }
                cmd.add("-nln");
                cmd.add(layerName);
                if (schema.srid() != null && schema.srid() > 0) {
                    cmd.add("-a_srs");
                    cmd.add("EPSG:" + schema.srid());
                }
                cmd.add(stageGdbDir.toAbsolutePath().toString());
                cmd.add(stageGpkg.toAbsolutePath().toString());
                cmd.add(layerName);

                GdalCliSupport.CommandResult res = GdalCliSupport.run(cmd, driverOpts.getCommandTimeout());
                if (res.exitCode() != 0) {
                    throw new GisDriverException("ogr2ogr 写入 FileGDB 图层 '" + layerName + "' 失败（exit="
                            + res.exitCode() + "）: " + res.stderr().trim());
                }
                gdbCreated = true;
                return count;
            } catch (GisDriverException e) {
                throw e;
            } catch (Exception e) {
                throw new GisDriverException("写出 FileGDB 图层 '" + layerName + "' 失败: " + e.getMessage(), e);
            } finally {
                TempWorkspace.deleteRecursively(layerWorkDir);
            }
        }

        @Override
        public Path finish(GisOutputTarget target) {
            try {
                if (!gdbCreated || !Files.exists(stageGdbDir)) {
                    throw new GisDriverException("FileGDB 未写入任何图层数据");
                }
                if (target.isStream()) {
                    ZipUtils.zipDirectory(gdbContainerParent, target.outputStream().orElseThrow());
                    return null;
                }
                Path outPath = target.path().orElseThrow();
                if (target.isZipPath()) {
                    ZipUtils.zipDirectory(gdbContainerParent, outPath);
                    return outPath;
                }
                // 目标为本地 .gdb 目录：先清理已有目录再完整拷贝
                TempWorkspace.deleteRecursively(outPath);
                copyDirectory(stageGdbDir, outPath);
                return outPath;
            } catch (IOException e) {
                throw new GisDriverException("封装输出 FileGDB 产物失败: " + e.getMessage(), e);
            }
        }

        @Override
        public void close() {
        }

        private void copyDirectory(Path src, Path dst) throws IOException {
            try (Stream<Path> walk = Files.walk(src)) {
                for (Path p : walk.toList()) {
                    Path rel = src.relativize(p);
                    Path target = dst.resolve(rel);
                    if (Files.isDirectory(p)) {
                        Files.createDirectories(target);
                    } else {
                        if (target.getParent() != null) {
                            Files.createDirectories(target.getParent());
                        }
                        Files.copy(p, target, StandardCopyOption.REPLACE_EXISTING);
                    }
                }
            }
        }
    }
}
