package com.yonsion.easygis.engine;

import com.yonsion.easygis.EasyGis;
import com.yonsion.easygis.annotation.GisField;
import com.yonsion.easygis.annotation.GisGeometry;
import com.yonsion.easygis.exception.GisConversionException;
import com.yonsion.easygis.exception.GisSecurityException;
import com.yonsion.easygis.io.GisInputSources;
import com.yonsion.easygis.io.TempWorkspace;
import com.yonsion.easygis.io.TempWorkspaceManager;
import com.yonsion.easygis.io.ZipUtils;
import com.yonsion.easygis.model.ErrorStrategy;
import com.yonsion.easygis.model.ReadResult;
import com.yonsion.easygis.security.SecurityInterceptorChain;
import com.yonsion.easygis.security.SecurityProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.locationtech.jts.geom.Point;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 流式分批/取消/进度、FAIL_FAST 与 SKIP_COLLECT 错行报告（含 maxErrorCollect 截断）、
 * 临时工作空间清理及安全防线 SPI（默认关闭 / 开启生效）综合测试。
 */
class StreamingErrorAndGovernanceTest {

    @TempDir
    Path tempDir;

    public static class StrictNumEntity {
        @GisField("NUM")
        private Integer num;
        @GisGeometry
        private Point geom;

        public Integer getNum() { return num; }
        public Point getGeom() { return geom; }
    }

    @Test
    void shouldSupportFailFastAndSkipCollectWithBoundedJsonErrorReport() throws Exception {
        // 构造 5 条要素，其中 3 条的 NUM 为非法数字
        String geojson = """
                {
                  "type": "FeatureCollection",
                  "features": [
                    {"type":"Feature","id":"f1","geometry":{"type":"Point","coordinates":[113,22]},"properties":{"NUM":"10"}},
                    {"type":"Feature","id":"f2","geometry":{"type":"Point","coordinates":[113,22]},"properties":{"NUM":"BAD_1"}},
                    {"type":"Feature","id":"f3","geometry":{"type":"Point","coordinates":[113,22]},"properties":{"NUM":"BAD_2"}},
                    {"type":"Feature","id":"f4","geometry":{"type":"Point","coordinates":[113,22]},"properties":{"NUM":"20"}},
                    {"type":"Feature","id":"f5","geometry":{"type":"Point","coordinates":[113,22]},"properties":{"NUM":"BAD_3"}}
                  ]
                }
                """;
        Path file = tempDir.resolve("dirty.geojson");
        Files.writeString(file, geojson, StandardCharsets.UTF_8);

        // 1. FAIL_FAST 模式遇错即停
        assertThatThrownBy(() -> EasyGis.read(file, StrictNumEntity.class)
                .errorStrategy(ErrorStrategy.FAIL_FAST)
                .doReadSync())
                .isInstanceOf(GisConversionException.class);

        // 2. SKIP_COLLECT 模式跳过脏数据并按 maxErrorCollect=2 防 OOM 截断收集
        List<StrictNumEntity> valid = new ArrayList<>();
        List<ProgressEvent> events = new ArrayList<>();
        ReadResult rr = EasyGis.read(file, StrictNumEntity.class)
                .batchSize(1)
                .errorStrategy(ErrorStrategy.SKIP_COLLECT)
                .maxErrorCollect(2)
                .progressListener(events::add)
                .doRead(batch -> valid.addAll(batch.records()));

        assertThat(valid).extracting(StrictNumEntity::getNum).containsExactly(10, 20);
        assertThat(rr.successCount()).isEqualTo(2);
        assertThat(rr.errorCount()).isEqualTo(3);
        assertThat(rr.errorReport().getTotalErrors()).isEqualTo(3);
        assertThat(rr.errorReport().isTruncated()).isTrue();
        assertThat(rr.errorReport().getItems()).hasSize(2);
        assertThat(rr.errorReport().toJson()).contains("BAD_1").contains("\"truncated\" : true");
        assertThat(events).isNotEmpty();

        // 3. CancellationToken 中途取消测试
        CancellationToken token = CancellationToken.create();
        List<StrictNumEntity> cancelledItems = new ArrayList<>();
        ReadResult cancelledRes = EasyGis.read(file, StrictNumEntity.class)
                .batchSize(1)
                .errorStrategy(ErrorStrategy.SKIP_COLLECT)
                .cancellationToken(token)
                .doRead(batch -> {
                    cancelledItems.addAll(batch.records());
                    token.cancel();
                });
        assertThat(cancelledRes.cancelled()).isTrue();
        assertThat(cancelledItems).hasSize(1);
    }

    @Test
    void shouldCleanTempWorkspaceOnCloseAndSweepExpiredOrphans() throws Exception {
        TempWorkspaceManager manager = new TempWorkspaceManager(tempDir.resolve("ws-root"));
        Path createdDir;
        try (TempWorkspace ws = manager.createWorkspace("test", SecurityInterceptorChain.empty(), 0)) {
            createdDir = ws.directory();
            Files.writeString(ws.resolve("a.txt"), "hello", StandardCharsets.UTF_8);
            assertThat(Files.exists(createdDir)).isTrue();
        }
        assertThat(Files.exists(createdDir)).isFalse();

        // 制造一个超期孤儿目录，验证定时兜底清扫能力
        Path orphan = manager.getRootDir().resolve("orphan-old");
        Files.createDirectories(orphan);
        Files.setLastModifiedTime(orphan, FileTime.from(Instant.now().minus(Duration.ofHours(5))));

        int cleaned = manager.cleanupExpired(Duration.ofHours(2));
        assertThat(cleaned).isEqualTo(1);
        assertThat(Files.exists(orphan)).isFalse();
    }

    @Test
    void shouldKeepSecurityInterceptorsDisabledByDefaultAndEnforceWhenEnabled() throws Exception {
        // 默认全部关闭：不拦截私网 URL、超大文件、Zip 限制
        SecurityProperties defaults = new SecurityProperties();
        SecurityInterceptorChain defaultChain = new SecurityInterceptorChain(defaults.buildDefaultInterceptors());
        assertThatCode(() -> defaultChain.validateUrl(URI.create("http://127.0.0.1/test.zip"))).doesNotThrowAnyException();
        assertThatCode(() -> defaultChain.validateInputSource(
                GisInputSources.fromBytes(new byte[1024], "demo.exe"))).doesNotThrowAnyException();

        // 按需开启后，SSRF、文件策略、ZipSlip 与磁盘配额全部生效
        SecurityProperties strict = new SecurityProperties();
        strict.setUrlSsrfEnabled(true);
        strict.setFilePolicyEnabled(true);
        strict.setMaxFileSizeBytes(100);
        strict.setAllowedExtensions(java.util.Set.of("shp", "zip"));
        strict.setZipGuardEnabled(true);
        strict.setMaxZipEntryCount(1);
        strict.setDiskQuotaEnabled(true);
        strict.setMinFreeDiskBytes(Long.MAX_VALUE / 2);

        SecurityInterceptorChain strictChain = new SecurityInterceptorChain(strict.buildDefaultInterceptors());

        // 1. SSRF 拦截回环地址与非法协议
        assertThatThrownBy(() -> strictChain.validateUrl(URI.create("http://127.0.0.1/a.zip")))
                .isInstanceOf(GisSecurityException.class)
                .hasMessageContaining("SSRF");
        assertThatThrownBy(() -> strictChain.validateUrl(URI.create("file:///etc/passwd")))
                .isInstanceOf(GisSecurityException.class)
                .hasMessageContaining("scheme");

        // 2. 文件体积与白名单拦截
        assertThatThrownBy(() -> strictChain.validateInputSource(GisInputSources.fromBytes(new byte[200], "a.zip")))
                .isInstanceOf(GisSecurityException.class);
        assertThatThrownBy(() -> strictChain.validateInputSource(GisInputSources.fromBytes(new byte[10], "a.exe")))
                .isInstanceOf(GisSecurityException.class);

        // 3. ZipSlip 路径穿越拦截
        ByteArrayOutputStream evilZip = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(evilZip)) {
            zos.putNextEntry(new ZipEntry("../escape.txt"));
            zos.write("evil".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        Path evilZipPath = tempDir.resolve("evil.zip");
        Files.write(evilZipPath, evilZip.toByteArray());
        assertThatThrownBy(() -> ZipUtils.unzip(evilZipPath, tempDir.resolve("unpack"), strictChain))
                .isInstanceOf(GisSecurityException.class)
                .hasMessageContaining("ZipSlip");

        // 4. 磁盘可用空间配额拦截
        assertThatThrownBy(() -> strictChain.validateDiskQuota(tempDir, 1024))
                .isInstanceOf(GisSecurityException.class);
    }
}
