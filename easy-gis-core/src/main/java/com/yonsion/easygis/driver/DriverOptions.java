package com.yonsion.easygis.driver;

import com.yonsion.easygis.model.ShpFieldNameStrategy;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * 传递给读写驱动的通用运行时参数。
 */
public final class DriverOptions {

    private final Charset charset;
    private final String gdalBinDir;
    private final String ogrinfoPath;
    private final String ogr2ogrPath;
    private final Duration commandTimeout;
    private final ShpFieldNameStrategy shpFieldNameStrategy;
    private final boolean mdbExperimentalWriteEnabled;

    private DriverOptions(Builder builder) {
        this.charset = builder.charset != null ? builder.charset : StandardCharsets.UTF_8;
        this.gdalBinDir = builder.gdalBinDir;
        this.ogrinfoPath = (builder.ogrinfoPath != null && !builder.ogrinfoPath.isBlank()) ? builder.ogrinfoPath : "ogrinfo";
        this.ogr2ogrPath = (builder.ogr2ogrPath != null && !builder.ogr2ogrPath.isBlank()) ? builder.ogr2ogrPath : "ogr2ogr";
        this.commandTimeout = builder.commandTimeout != null ? builder.commandTimeout : Duration.ofMinutes(10);
        this.shpFieldNameStrategy = builder.shpFieldNameStrategy != null
                ? builder.shpFieldNameStrategy : ShpFieldNameStrategy.AUTO_TRUNCATE_DEDUP;
        this.mdbExperimentalWriteEnabled = builder.mdbExperimentalWriteEnabled;
    }

    public static DriverOptions defaults() {
        return builder().build();
    }

    public static Builder builder() {
        return new Builder();
    }

    public Charset getCharset() {
        return charset;
    }

    public String getGdalBinDir() {
        return gdalBinDir;
    }

    public String getOgrinfoPath() {
        return ogrinfoPath;
    }

    public String getOgr2ogrPath() {
        return ogr2ogrPath;
    }

    public Duration getCommandTimeout() {
        return commandTimeout;
    }

    public ShpFieldNameStrategy getShpFieldNameStrategy() {
        return shpFieldNameStrategy;
    }

    public boolean isMdbExperimentalWriteEnabled() {
        return mdbExperimentalWriteEnabled;
    }

    public static final class Builder {
        private Charset charset = StandardCharsets.UTF_8;
        private String gdalBinDir;
        private String ogrinfoPath = "ogrinfo";
        private String ogr2ogrPath = "ogr2ogr";
        private Duration commandTimeout = Duration.ofMinutes(10);
        private ShpFieldNameStrategy shpFieldNameStrategy = ShpFieldNameStrategy.AUTO_TRUNCATE_DEDUP;
        private boolean mdbExperimentalWriteEnabled = true;

        public Builder charset(Charset charset) {
            this.charset = charset;
            return this;
        }

        public Builder gdalBinDir(String gdalBinDir) {
            this.gdalBinDir = gdalBinDir;
            return this;
        }

        public Builder ogrinfoPath(String ogrinfoPath) {
            this.ogrinfoPath = ogrinfoPath;
            return this;
        }

        public Builder ogr2ogrPath(String ogr2ogrPath) {
            this.ogr2ogrPath = ogr2ogrPath;
            return this;
        }

        public Builder commandTimeout(Duration commandTimeout) {
            this.commandTimeout = commandTimeout;
            return this;
        }

        public Builder shpFieldNameStrategy(ShpFieldNameStrategy strategy) {
            this.shpFieldNameStrategy = strategy;
            return this;
        }

        public Builder mdbExperimentalWriteEnabled(boolean enabled) {
            this.mdbExperimentalWriteEnabled = enabled;
            return this;
        }

        public DriverOptions build() {
            return new DriverOptions(this);
        }
    }
}
