package com.yonsion.easygis.autoconfigure;

import com.yonsion.easygis.mapping.LayerMappingConfig;
import com.yonsion.easygis.model.ErrorStrategy;
import com.yonsion.easygis.model.ShpFieldNameStrategy;
import com.yonsion.easygis.security.SecurityProperties;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.NestedConfigurationProperty;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * EasyGIS Spring Boot 配置绑定属性（前缀 {@code easy-gis}）。
 */
@ConfigurationProperties(prefix = "easy-gis")
public class EasyGisProperties {

    /**
     * 统一临时工作空间根目录（默认 ${java.io.tmpdir}/easy-gis）。
     */
    private String tempDir;

    /**
     * 临时目录定时兜底清扫配置。
     */
    private TempCleanupProperties tempCleanup = new TempCleanupProperties();

    /**
     * 坐标系转换默认策略。
     */
    private CrsProperties crs = new CrsProperties();

    /**
     * 导入（Read）默认参数。
     */
    private ReadProperties read = new ReadProperties();

    /**
     * 导出（Write）默认参数。
     */
    private WriteProperties write = new WriteProperties();

    /**
     * GDAL CLI 路径与超时配置。
     */
    private GdalProperties gdal = new GdalProperties();

    /**
     * 安全防线 SPI 配置（所有安全校验默认关闭，按需通过配置开启）。
     */
    @NestedConfigurationProperty
    private SecurityProperties security = new SecurityProperties();

    /**
     * 第 3 级静态 YAML/JSON 全局字段映射配置（key 为图层名或 POJO 类名）。
     */
    private Map<String, LayerMappingConfig> mappings = new LinkedHashMap<>();

    public String getTempDir() {
        return tempDir;
    }

    public void setTempDir(String tempDir) {
        this.tempDir = tempDir;
    }

    public TempCleanupProperties getTempCleanup() {
        return tempCleanup;
    }

    public void setTempCleanup(TempCleanupProperties tempCleanup) {
        this.tempCleanup = tempCleanup != null ? tempCleanup : new TempCleanupProperties();
    }

    public CrsProperties getCrs() {
        return crs;
    }

    public void setCrs(CrsProperties crs) {
        this.crs = crs != null ? crs : new CrsProperties();
    }

    public ReadProperties getRead() {
        return read;
    }

    public void setRead(ReadProperties read) {
        this.read = read != null ? read : new ReadProperties();
    }

    public WriteProperties getWrite() {
        return write;
    }

    public void setWrite(WriteProperties write) {
        this.write = write != null ? write : new WriteProperties();
    }

    public GdalProperties getGdal() {
        return gdal;
    }

    public void setGdal(GdalProperties gdal) {
        this.gdal = gdal != null ? gdal : new GdalProperties();
    }

    public SecurityProperties getSecurity() {
        return security;
    }

    public void setSecurity(SecurityProperties security) {
        this.security = security != null ? security : new SecurityProperties();
    }

    public Map<String, LayerMappingConfig> getMappings() {
        return mappings;
    }

    public void setMappings(Map<String, LayerMappingConfig> mappings) {
        this.mappings = mappings != null ? new LinkedHashMap<>(mappings) : new LinkedHashMap<>();
    }

    public static class TempCleanupProperties {
        private boolean enabled = true;
        private Duration maxAge = Duration.ofHours(2);
        private Duration interval = Duration.ofMinutes(30);

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public Duration getMaxAge() {
            return maxAge;
        }

        public void setMaxAge(Duration maxAge) {
            this.maxAge = maxAge;
        }

        public Duration getInterval() {
            return interval;
        }

        public void setInterval(Duration interval) {
            this.interval = interval;
        }
    }

    public static class CrsProperties {
        private boolean forceXy = true;
        private boolean lenient = true;
        private Integer defaultSourceSrid;

        public boolean isForceXy() {
            return forceXy;
        }

        public void setForceXy(boolean forceXy) {
            this.forceXy = forceXy;
        }

        public boolean isLenient() {
            return lenient;
        }

        public void setLenient(boolean lenient) {
            this.lenient = lenient;
        }

        public Integer getDefaultSourceSrid() {
            return defaultSourceSrid;
        }

        public void setDefaultSourceSrid(Integer defaultSourceSrid) {
            this.defaultSourceSrid = defaultSourceSrid;
        }
    }

    public static class ReadProperties {
        private int defaultBatchSize = 1000;
        private ErrorStrategy errorStrategy = ErrorStrategy.FAIL_FAST;
        private int maxErrorCollect = 1000;
        private String defaultCharset = "UTF-8";

        public int getDefaultBatchSize() {
            return defaultBatchSize;
        }

        public void setDefaultBatchSize(int defaultBatchSize) {
            this.defaultBatchSize = defaultBatchSize;
        }

        public ErrorStrategy getErrorStrategy() {
            return errorStrategy;
        }

        public void setErrorStrategy(ErrorStrategy errorStrategy) {
            this.errorStrategy = errorStrategy;
        }

        public int getMaxErrorCollect() {
            return maxErrorCollect;
        }

        public void setMaxErrorCollect(int maxErrorCollect) {
            this.maxErrorCollect = maxErrorCollect;
        }

        public String getDefaultCharset() {
            return defaultCharset;
        }

        public void setDefaultCharset(String defaultCharset) {
            this.defaultCharset = defaultCharset;
        }
    }

    public static class WriteProperties {
        private ErrorStrategy errorStrategy = ErrorStrategy.FAIL_FAST;
        private int maxErrorCollect = 1000;
        private String defaultCharset = "UTF-8";
        private ShpFieldNameStrategy shpFieldNameStrategy = ShpFieldNameStrategy.AUTO_TRUNCATE_DEDUP;
        private boolean mdbExperimentalWriteEnabled = true;

        public ErrorStrategy getErrorStrategy() {
            return errorStrategy;
        }

        public void setErrorStrategy(ErrorStrategy errorStrategy) {
            this.errorStrategy = errorStrategy;
        }

        public int getMaxErrorCollect() {
            return maxErrorCollect;
        }

        public void setMaxErrorCollect(int maxErrorCollect) {
            this.maxErrorCollect = maxErrorCollect;
        }

        public String getDefaultCharset() {
            return defaultCharset;
        }

        public void setDefaultCharset(String defaultCharset) {
            this.defaultCharset = defaultCharset;
        }

        public ShpFieldNameStrategy getShpFieldNameStrategy() {
            return shpFieldNameStrategy;
        }

        public void setShpFieldNameStrategy(ShpFieldNameStrategy shpFieldNameStrategy) {
            this.shpFieldNameStrategy = shpFieldNameStrategy;
        }

        public boolean isMdbExperimentalWriteEnabled() {
            return mdbExperimentalWriteEnabled;
        }

        public void setMdbExperimentalWriteEnabled(boolean mdbExperimentalWriteEnabled) {
            this.mdbExperimentalWriteEnabled = mdbExperimentalWriteEnabled;
        }
    }

    public static class GdalProperties {
        private String binDir;
        private String ogrinfoPath = "ogrinfo";
        private String ogr2ogrPath = "ogr2ogr";
        private Duration commandTimeout = Duration.ofMinutes(10);

        public String getBinDir() {
            return binDir;
        }

        public void setBinDir(String binDir) {
            this.binDir = binDir;
        }

        public String getOgrinfoPath() {
            return ogrinfoPath;
        }

        public void setOgrinfoPath(String ogrinfoPath) {
            this.ogrinfoPath = ogrinfoPath;
        }

        public String getOgr2ogrPath() {
            return ogr2ogrPath;
        }

        public void setOgr2ogrPath(String ogr2ogrPath) {
            this.ogr2ogrPath = ogr2ogrPath;
        }

        public Duration getCommandTimeout() {
            return commandTimeout;
        }

        public void setCommandTimeout(Duration commandTimeout) {
            this.commandTimeout = commandTimeout;
        }
    }
}
