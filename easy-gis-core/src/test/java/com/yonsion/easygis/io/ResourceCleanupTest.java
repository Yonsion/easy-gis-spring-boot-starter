package com.yonsion.easygis.io;

import com.yonsion.easygis.EasyGis;
import com.yonsion.easygis.GisWriteBuilder;
import com.yonsion.easygis.converter.GeometryCodec;
import com.yonsion.easygis.driver.DriverOptions;
import com.yonsion.easygis.driver.DriverReadRequest;
import com.yonsion.easygis.driver.filegdb.GdalCliSupport;
import com.yonsion.easygis.driver.geojson.GeoJsonDataReader;
import com.yonsion.easygis.engine.EasyGisEngine;
import com.yonsion.easygis.engine.GisWriter;
import com.yonsion.easygis.engine.WriteLayerSpec;
import com.yonsion.easygis.exception.GisDriverException;
import com.yonsion.easygis.exception.GisSecurityException;
import com.yonsion.easygis.mapping.MappingConfig;
import com.yonsion.easygis.model.GisDatasetMetadata;
import com.yonsion.easygis.model.GisFormat;
import com.yonsion.easygis.security.SecurityProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.charset.UnsupportedCharsetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * IO 流、文件句柄、子进程与工作空间在正常/异常路径下的规范回收回归测试。
 */
class ResourceCleanupTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldCloseInputStreamWhenMalformedGeoJsonFailsToOpen() throws Exception {
        Path subDir = tempDir.resolve("geojson-leak-check");
        Files.createDirectories(subDir);
        Path malformed = subDir.resolve("broken.geojson");
        // 超过 Jackson 8KB 读缓冲区的损坏 GeoJSON，确保解析报错时未触及 EOF，真实暴露 InputStream 泄漏
        String padding = " ".repeat(32 * 1024);
        Files.writeString(malformed, "{\"type\":\"FeatureCollection\",\"crs\":{bad_json" + padding, StandardCharsets.UTF_8);

        GeoJsonDataReader reader = new GeoJsonDataReader();
        assertThatThrownBy(() -> reader.openLayer(malformed, new DriverReadRequest(null, null, null, DriverOptions.defaults())))
                .isInstanceOf(GisDriverException.class);

        // 若 InputStream/JsonParser 未关闭，在 Windows 上重命名包含该文件的目录必然因未关闭句柄报 AccessDeniedException
        Path renamedDir = tempDir.resolve("geojson-leak-check-renamed");
        Files.move(subDir, renamedDir);
        assertThat(Files.exists(renamedDir)).isTrue();
    }

    @Test
    void shouldCloseReaderAndRunCallbackWhenGeoJsonSeqEncountersRuntimeError() {
        AtomicBoolean readerClosed = new AtomicBoolean(false);
        AtomicBoolean callbackRan = new AtomicBoolean(false);
        java.io.BufferedReader br = new java.io.BufferedReader(
                new java.io.StringReader("{\"type\":\"Feature\",\"geometry\":{\"type\":\"BogusType\",\"coordinates\":[]},\"properties\":{}}\n")) {
            @Override
            public void close() throws IOException {
                readerClosed.set(true);
                super.close();
            }
        };

        var iter = GeoJsonDataReader.openGeoJsonSeqReader(br, "L1", null, () -> callbackRan.set(true));
        assertThatThrownBy(iter::hasNext).isInstanceOf(RuntimeException.class);
        assertThat(readerClosed.get()).isTrue();
        assertThat(callbackRan.get()).isTrue();
    }

    @Test
    void shouldNotCloseCallerStreamsInZipUtils() throws Exception {
        Path srcDir = tempDir.resolve("zip-src");
        Files.createDirectories(srcDir);
        Files.writeString(srcDir.resolve("hello.txt"), "easy-gis", StandardCharsets.UTF_8);

        ByteArrayOutputStream rawOut = new ByteArrayOutputStream();
        AtomicBoolean outClosed = new AtomicBoolean(false);
        FilterOutputStream trackingOut = new FilterOutputStream(rawOut) {
            @Override
            public void close() throws IOException {
                outClosed.set(true);
                super.close();
            }
        };

        ZipUtils.zipDirectory(srcDir, trackingOut);
        assertThat(outClosed.get()).isFalse();

        // 验证生成的 Zip 字节流完整可读
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(rawOut.toByteArray()))) {
            ZipEntry entry = zis.getNextEntry();
            assertThat(entry).isNotNull();
            assertThat(entry.getName()).isEqualTo("hello.txt");
            assertThat(new String(zis.readAllBytes(), StandardCharsets.UTF_8)).isEqualTo("easy-gis");
        }

        // 验证 unzip(InputStream, ...) 也不应强制关闭调用方传入的 InputStream
        AtomicBoolean inClosed = new AtomicBoolean(false);
        FilterInputStream trackingIn = new FilterInputStream(new ByteArrayInputStream(rawOut.toByteArray())) {
            @Override
            public void close() throws IOException {
                inClosed.set(true);
                super.close();
            }
        };
        Path unpackDir = tempDir.resolve("zip-unpack");
        ZipUtils.unzip(trackingIn, unpackDir, null);
        assertThat(inClosed.get()).isFalse();
        assertThat(Files.readString(unpackDir.resolve("hello.txt"), StandardCharsets.UTF_8)).isEqualTo("easy-gis");
    }

    @Test
    void shouldClosePassedStreamEvenWhenOpenWriterFails() {
        SecurityProperties strictQuota = new SecurityProperties();
        strictQuota.setDiskQuotaEnabled(true);
        strictQuota.setMinFreeDiskBytes(Long.MAX_VALUE / 2);

        EasyGisEngine engine = EasyGisEngine.builder()
                .workspaceManager(new TempWorkspaceManager(tempDir.resolve("ws")))
                .securityProperties(strictQuota)
                .build();

        AtomicBoolean streamClosed = new AtomicBoolean(false);
        Stream<Map<String, Object>> stream = Stream.<Map<String, Object>>of(Map.of("k", "v"))
                .onClose(() -> streamClosed.set(true));

        @SuppressWarnings("unchecked")
        Class<Map<String, Object>> mapClass = (Class<Map<String, Object>>) (Class<?>) Map.class;
        GisWriteBuilder<Map<String, Object>> builder = new GisWriteBuilder<>(
                engine,
                GisOutputTarget.toPath(tempDir.resolve("never.geojson")),
                mapClass
        ).format(GisFormat.GEO_JSON);

        assertThatThrownBy(() -> builder.doWrite(stream))
                .isInstanceOf(GisSecurityException.class);
        assertThat(streamClosed.get()).isTrue();
    }

    @Test
    void shouldNotInvokeFinishWhenGisWriterFailsBeforeWriteLayer() {
        Path wsRoot = tempDir.resolve("writer-fail-ws");
        EasyGisEngine engine = EasyGisEngine.builder()
                .workspaceManager(new TempWorkspaceManager(wsRoot))
                .build();
        Path outFile = tempDir.resolve("failed-before-layer.geojson");

        MappingConfig badCharsetConfig = MappingConfig.create();
        badCharsetConfig.getDefaultLayer().setCharset("NO_SUCH_CHARSET_999");

        Throwable caught = null;
        try (GisWriter writer = engine.openWriter(
                GisFormat.GEO_JSON,
                GisOutputTarget.toPath(outFile),
                DriverOptions.defaults(),
                null,
                10,
                null,
                null)) {
            writer.write(WriteLayerSpec.ofMap("L1").mappingConfig(badCharsetConfig), List.of());
        } catch (Throwable t) {
            caught = t;
        }

        assertThat(caught).isInstanceOf(UnsupportedCharsetException.class);
        // close() 不应再误调 finish() 产生 suppressed 的 "未写入任何图层数据" 异常
        assertThat(caught.getSuppressed()).isEmpty();
        assertThat(Files.exists(outFile)).isFalse();
        // 临时工作空间应已被彻底清理
        try (Stream<Path> remaining = Files.exists(wsRoot) ? Files.list(wsRoot) : Stream.empty()) {
            assertThat(remaining.toList()).isEmpty();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void shouldReadReadOnlyMdbFileSuccessfully() {
        Path mdbPath = tempDir.resolve("readonly.mdb");
        Map<String, Object> row = Map.of(
                "NAME", "demo",
                "geometry", GeometryCodec.fromWkt("POINT (113.2 23.1)")
        );
        EasyGis.writeMap(mdbPath)
                .format(GisFormat.PERSONAL_GDB)
                .layer("PTS")
                .targetSrid(4326)
                .doWrite(List.of(row));

        assertThat(mdbPath.toFile().setReadOnly()).isTrue();
        try {
            GisDatasetMetadata meta = EasyGis.metadata(mdbPath).preview();
            assertThat(meta.layers()).hasSize(1);
            List<Map<String, Object>> records = EasyGis.readMap(mdbPath).layer("PTS").doReadSync();
            assertThat(records).hasSize(1);
            assertThat(records.get(0).get("NAME")).isEqualTo("demo");
        } finally {
            mdbPath.toFile().setWritable(true);
        }
    }

    @Test
    void shouldDestroyChildProcessAndRestoreInterruptFlagOnGdalCliInterrupt() throws Exception {
        Set<Long> beforePids = ProcessHandle.current().children()
                .map(ProcessHandle::pid)
                .collect(Collectors.toSet());

        boolean windows = System.getProperty("os.name").toLowerCase().contains("win");
        List<String> sleepCmd = windows
                ? List.of("cmd", "/c", "ping", "-n", "20", "127.0.0.1")
                : List.of("sh", "-c", "sleep 20");

        AtomicReference<Throwable> thrown = new AtomicReference<>();
        AtomicBoolean interruptedAfter = new AtomicBoolean(false);

        Thread runner = new Thread(() -> {
            try {
                GdalCliSupport.run(sleepCmd, Duration.ofSeconds(30));
            } catch (Throwable t) {
                thrown.set(t);
                interruptedAfter.set(Thread.currentThread().isInterrupted());
            }
        }, "test-gdal-interrupt");
        runner.start();

        // 等待子进程真正启动后再发起中断
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            boolean spawned = ProcessHandle.current().children().anyMatch(h -> !beforePids.contains(h.pid()));
            if (spawned) {
                break;
            }
            Thread.sleep(50);
        }
        runner.interrupt();
        runner.join(5000);

        assertThat(runner.isAlive()).isFalse();
        assertThat(thrown.get()).isInstanceOf(GisDriverException.class);
        assertThat(interruptedAfter.get()).isTrue();

        // 验证此次派生的子进程均已终止，无孤儿进程残留
        List<ProcessHandle> leaked = ProcessHandle.current().children()
                .filter(h -> !beforePids.contains(h.pid()) && h.isAlive())
                .toList();
        try {
            assertThat(leaked).isEmpty();
        } finally {
            leaked.forEach(ProcessHandle::destroyForcibly);
        }
    }
}
