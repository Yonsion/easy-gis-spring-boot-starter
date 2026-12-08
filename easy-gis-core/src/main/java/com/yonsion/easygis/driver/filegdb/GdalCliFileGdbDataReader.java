package com.yonsion.easygis.driver.filegdb;

import com.yonsion.easygis.driver.CloseableIterator;
import com.yonsion.easygis.driver.DriverOptions;
import com.yonsion.easygis.driver.DriverReadRequest;
import com.yonsion.easygis.driver.GisDataReader;
import com.yonsion.easygis.driver.geojson.GeoJsonDataReader;
import com.yonsion.easygis.exception.GisDriverException;
import com.yonsion.easygis.model.BoundingBox;
import com.yonsion.easygis.model.CrsInfo;
import com.yonsion.easygis.model.GisDatasetMetadata;
import com.yonsion.easygis.model.GisFormat;
import com.yonsion.easygis.model.GisLayerMetadata;
import com.yonsion.easygis.model.GisRecord;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 基于 GDAL CLI 流式桥接的 ESRI FileGDB（.gdb）读取驱动：
 * <ul>
 *     <li>元数据预览：执行 {@code ogrinfo -ro -al -so <gdbPath>} 并解析图层、字段、范围与空间参考</li>
 *     <li>流式读取：执行 {@code ogr2ogr -f GeoJSONSeq /vsistdout/ <gdbPath> <layerName>} 逐行管道读取，低内存零 JNI 崩溃风险</li>
 * </ul>
 */
public class GdalCliFileGdbDataReader implements GisDataReader {

    @Override
    public boolean supports(GisFormat format) {
        return format == GisFormat.FILE_GDB;
    }

    @Override
    public GisDatasetMetadata readMetadata(Path resolvedPath, DriverOptions options) {
        DriverOptions opts = options != null ? options : DriverOptions.defaults();
        String ogrinfo = GdalCliSupport.resolveExecutable(opts.getOgrinfoPath(), opts);
        List<String> cmd = List.of(ogrinfo, "-ro", "-al", "-so", resolvedPath.toAbsolutePath().toString());
        GdalCliSupport.CommandResult result = GdalCliSupport.run(cmd, opts.getCommandTimeout());
        if (result.exitCode() != 0) {
            String detail = !result.stderr().isBlank() ? result.stderr().trim() : result.stdout().trim();
            throw new GisDriverException("ogrinfo 读取 FileGDB 元数据失败（exit=" + result.exitCode() + "）: " + detail);
        }
        return OgrInfoOutputParser.parse(result.stdout(), resolvedPath.getFileName().toString(), GisFormat.FILE_GDB);
    }

    @Override
    public CloseableIterator<GisRecord> openLayer(Path resolvedPath, DriverReadRequest request) {
        DriverOptions opts = request.options() != null ? request.options() : DriverOptions.defaults();
        GisDatasetMetadata meta = readMetadata(resolvedPath, opts);
        GisLayerMetadata layerMeta = meta.findLayer(request.layerName())
                .orElseThrow(() -> new GisDriverException("FileGDB 中未找到图层: " + request.layerName()));

        String ogr2ogr = GdalCliSupport.resolveExecutable(opts.getOgr2ogrPath(), opts);
        List<String> cmd = new ArrayList<>();
        cmd.add(ogr2ogr);
        cmd.add("-f");
        cmd.add("GeoJSONSeq");
        // 显式关闭 RFC7946 强制重投影，保留源图层原生坐标系，由统一 CrsTransformer 精确控制重投影
        cmd.add("-lco");
        cmd.add("RFC7946=NO");
        if (request.spatialPushdownBBox() != null) {
            BoundingBox b = request.spatialPushdownBBox();
            cmd.add("-spat");
            cmd.add(String.valueOf(b.minX()));
            cmd.add(String.valueOf(b.minY()));
            cmd.add(String.valueOf(b.maxX()));
            cmd.add(String.valueOf(b.maxY()));
        }
        cmd.add("/vsistdout/");
        cmd.add(resolvedPath.toAbsolutePath().toString());
        cmd.add(layerMeta.layerName());

        Process process = null;
        BufferedReader stdoutReader = null;
        Thread errDrainer = null;
        boolean handedOff = false;
        try {
            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.environment().putIfAbsent("CPL_DEBUG", "OFF");
            process = pb.start();
            // 立即关闭不使用的 stdin 管道
            GdalCliSupport.closeQuietly(process.getOutputStream());

            Process startedProcess = process;
            StringBuffer errBuf = new StringBuffer();
            errDrainer = new Thread(() -> {
                try (BufferedReader eb = new BufferedReader(new InputStreamReader(startedProcess.getErrorStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = eb.readLine()) != null) {
                        errBuf.append(line).append('\n');
                    }
                } catch (IOException ignored) {
                }
            }, "gdal-read-stderr");
            errDrainer.setDaemon(true);
            errDrainer.start();

            stdoutReader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
            CrsInfo layerCrs = layerMeta.crs() != null ? layerMeta.crs() : CrsInfo.unknown();

            Thread finalErrDrainer = errDrainer;
            handedOff = true;
            return GeoJsonDataReader.openGeoJsonSeqReader(stdoutReader, layerMeta.layerName(), layerCrs, () -> {
                boolean interrupted = Thread.interrupted();
                boolean exitedGracefully = false;
                try {
                    exitedGracefully = startedProcess.waitFor(500, TimeUnit.MILLISECONDS);
                    if (!exitedGracefully) {
                        GdalCliSupport.destroyProcessTree(startedProcess);
                        startedProcess.waitFor(3, TimeUnit.SECONDS);
                    }
                    finalErrDrainer.join(2000);
                } catch (InterruptedException e) {
                    interrupted = true;
                    GdalCliSupport.destroyProcessTree(startedProcess);
                } finally {
                    GdalCliSupport.closeQuietly(startedProcess.getErrorStream());
                    if (interrupted) {
                        Thread.currentThread().interrupt();
                    }
                }
                if (exitedGracefully) {
                    int code = startedProcess.exitValue();
                    if (code != 0) {
                        throw new GisDriverException("ogr2ogr 流式读取 FileGDB 失败（exit=" + code + "）: " + errBuf.toString().trim());
                    }
                }
            });
        } catch (IOException e) {
            throw new GisDriverException("启动 ogr2ogr 读取 FileGDB 失败: " + e.getMessage(), e);
        } finally {
            if (!handedOff) {
                GdalCliSupport.closeQuietly(stdoutReader);
                if (process != null) {
                    GdalCliSupport.destroyProcessTree(process);
                    GdalCliSupport.closeQuietly(process.getOutputStream());
                    GdalCliSupport.closeQuietly(process.getInputStream());
                    GdalCliSupport.closeQuietly(process.getErrorStream());
                }
            }
        }
    }
}
