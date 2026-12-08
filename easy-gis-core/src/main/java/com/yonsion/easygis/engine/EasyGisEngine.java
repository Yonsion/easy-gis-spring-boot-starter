package com.yonsion.easygis.engine;

import com.yonsion.easygis.converter.FieldConverter;
import com.yonsion.easygis.converter.FieldConverterRegistry;
import com.yonsion.easygis.crs.CrsTransformer;
import com.yonsion.easygis.crs.GeoToolsCrsTransformer;
import com.yonsion.easygis.driver.DriverOptions;
import com.yonsion.easygis.driver.DriverRegistry;
import com.yonsion.easygis.driver.GisDataReader;
import com.yonsion.easygis.driver.GisDataWriter;
import com.yonsion.easygis.driver.filegdb.GdalCliFileGdbDataReader;
import com.yonsion.easygis.driver.filegdb.GdalCliFileGdbDataWriter;
import com.yonsion.easygis.driver.geojson.GeoJsonDataReader;
import com.yonsion.easygis.driver.geojson.GeoJsonDataWriter;
import com.yonsion.easygis.driver.geopackage.GeoPackageDataReader;
import com.yonsion.easygis.driver.geopackage.GeoPackageDataWriter;
import com.yonsion.easygis.driver.mdb.ExperimentalJackcessMdbDataWriter;
import com.yonsion.easygis.driver.mdb.JackcessMdbDataReader;
import com.yonsion.easygis.driver.shapefile.ShapefileDataReader;
import com.yonsion.easygis.driver.shapefile.ShapefileDataWriter;
import com.yonsion.easygis.io.GisOutputTarget;
import com.yonsion.easygis.io.TempWorkspace;
import com.yonsion.easygis.io.TempWorkspaceManager;
import com.yonsion.easygis.mapping.GlobalMappingConfig;
import com.yonsion.easygis.mapping.MappingResolver;
import com.yonsion.easygis.mapping.RecordMapper;
import com.yonsion.easygis.model.ErrorStrategy;
import com.yonsion.easygis.model.GisFormat;
import com.yonsion.easygis.security.SecurityInterceptor;
import com.yonsion.easygis.security.SecurityInterceptorChain;
import com.yonsion.easygis.security.SecurityProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * EasyGIS 核心引擎上下文，统一持有驱动注册表、双向转换器、坐标系转换器、映射解析器、临时工作空间与安全防线链。
 * 既可独立构建运行（供静态 {@code EasyGis} 门面调用），也可由 Spring Boot 自动装配注入到 {@code EasyGisTemplate}。
 */
public class EasyGisEngine {

    private final DriverRegistry driverRegistry;
    private final FieldConverterRegistry converterRegistry;
    private final CrsTransformer crsTransformer;
    private final MappingResolver mappingResolver;
    private final RecordMapper recordMapper;
    private final TempWorkspaceManager workspaceManager;
    private final SecurityInterceptorChain securityChain;
    private final DriverOptions defaultDriverOptions;
    private final int defaultBatchSize;
    private final ErrorStrategy defaultReadErrorStrategy;
    private final ErrorStrategy defaultWriteErrorStrategy;
    private final int defaultMaxErrorCollect;
    private final Integer defaultSourceSrid;
    private final GisReadExecutor readExecutor;

    private EasyGisEngine(Builder builder) {
        List<GisDataReader> readers = new ArrayList<>(List.of(
                new ShapefileDataReader(),
                new GeoPackageDataReader(),
                new GeoJsonDataReader(),
                new GdalCliFileGdbDataReader(),
                new JackcessMdbDataReader()
        ));
        if (builder.extraReaders != null) {
            readers.addAll(builder.extraReaders);
        }

        List<GisDataWriter> writers = new ArrayList<>(List.of(
                new ShapefileDataWriter(),
                new GeoPackageDataWriter(),
                new GeoJsonDataWriter(),
                new GdalCliFileGdbDataWriter(),
                new ExperimentalJackcessMdbDataWriter()
        ));
        if (builder.extraWriters != null) {
            writers.addAll(builder.extraWriters);
        }

        this.driverRegistry = new DriverRegistry(readers, writers);
        this.converterRegistry = new FieldConverterRegistry(builder.extraConverters);
        this.crsTransformer = builder.crsTransformer != null
                ? builder.crsTransformer : new GeoToolsCrsTransformer(true, true);
        this.mappingResolver = new MappingResolver(builder.globalMappingConfig);
        this.recordMapper = new RecordMapper(this.converterRegistry);
        this.workspaceManager = builder.workspaceManager != null
                ? builder.workspaceManager : TempWorkspaceManager.defaultManager();

        List<SecurityInterceptor> interceptors = new ArrayList<>();
        SecurityProperties secProps = builder.securityProperties != null ? builder.securityProperties : new SecurityProperties();
        interceptors.addAll(secProps.buildDefaultInterceptors());
        if (builder.extraSecurityInterceptors != null) {
            interceptors.addAll(builder.extraSecurityInterceptors);
        }
        this.securityChain = new SecurityInterceptorChain(interceptors);

        this.defaultDriverOptions = builder.driverOptions != null ? builder.driverOptions : DriverOptions.defaults();
        this.defaultBatchSize = builder.defaultBatchSize > 0 ? builder.defaultBatchSize : 1000;
        this.defaultReadErrorStrategy = builder.defaultReadErrorStrategy != null
                ? builder.defaultReadErrorStrategy : ErrorStrategy.FAIL_FAST;
        this.defaultWriteErrorStrategy = builder.defaultWriteErrorStrategy != null
                ? builder.defaultWriteErrorStrategy : ErrorStrategy.FAIL_FAST;
        this.defaultMaxErrorCollect = builder.defaultMaxErrorCollect >= 0 ? builder.defaultMaxErrorCollect : 1000;
        this.defaultSourceSrid = builder.defaultSourceSrid;
        this.readExecutor = new GisReadExecutor(
                driverRegistry, mappingResolver, recordMapper, crsTransformer, workspaceManager, securityChain);
    }

    public static EasyGisEngine createDefault() {
        return builder().build();
    }

    public static Builder builder() {
        return new Builder();
    }

    public GisWriter openWriter(GisFormat format,
                                GisOutputTarget target,
                                DriverOptions driverOptions,
                                ErrorStrategy errorStrategy,
                                int maxErrorCollect,
                                ProgressListener progressListener,
                                CancellationToken cancellationToken) {
        GisFormat effectiveFormat = resolveOutputFormat(format, target);
        GisDataWriter dataWriter = driverRegistry.getWriter(effectiveFormat);
        TempWorkspace ws = workspaceManager.createWorkspace("write", securityChain, 0L);
        try {
            return new GisWriter(
                    effectiveFormat,
                    target,
                    ws,
                    dataWriter,
                    mappingResolver,
                    recordMapper,
                    crsTransformer,
                    driverOptions != null ? driverOptions : defaultDriverOptions,
                    errorStrategy != null ? errorStrategy : defaultWriteErrorStrategy,
                    maxErrorCollect >= 0 ? maxErrorCollect : defaultMaxErrorCollect,
                    progressListener,
                    cancellationToken
            );
        } catch (Throwable e) {
            ws.close();
            throw e;
        }
    }

    private GisFormat resolveOutputFormat(GisFormat explicit, GisOutputTarget target) {
        if (explicit != null && explicit != GisFormat.AUTO) {
            return explicit;
        }
        if (target.path().isPresent()) {
            String name = target.path().get().getFileName().toString().toLowerCase();
            if (name.endsWith(".shp")) return GisFormat.SHAPEFILE;
            if (name.endsWith(".gpkg")) return GisFormat.GEO_PACKAGE;
            if (name.endsWith(".geojson") || name.endsWith(".json")) return GisFormat.GEO_JSON;
            if (name.endsWith(".gdb")) return GisFormat.FILE_GDB;
            if (name.endsWith(".mdb")) return GisFormat.PERSONAL_GDB;
        }
        return GisFormat.SHAPEFILE;
    }

    public DriverRegistry getDriverRegistry() {
        return driverRegistry;
    }

    public FieldConverterRegistry getConverterRegistry() {
        return converterRegistry;
    }

    public CrsTransformer getCrsTransformer() {
        return crsTransformer;
    }

    public MappingResolver getMappingResolver() {
        return mappingResolver;
    }

    public RecordMapper getRecordMapper() {
        return recordMapper;
    }

    public TempWorkspaceManager getWorkspaceManager() {
        return workspaceManager;
    }

    public SecurityInterceptorChain getSecurityChain() {
        return securityChain;
    }

    public DriverOptions getDefaultDriverOptions() {
        return defaultDriverOptions;
    }

    public int getDefaultBatchSize() {
        return defaultBatchSize;
    }

    public ErrorStrategy getDefaultReadErrorStrategy() {
        return defaultReadErrorStrategy;
    }

    public ErrorStrategy getDefaultWriteErrorStrategy() {
        return defaultWriteErrorStrategy;
    }

    public int getDefaultMaxErrorCollect() {
        return defaultMaxErrorCollect;
    }

    public Integer getDefaultSourceSrid() {
        return defaultSourceSrid;
    }

    public GisReadExecutor getReadExecutor() {
        return readExecutor;
    }

    public static final class Builder {
        private List<GisDataReader> extraReaders = new ArrayList<>();
        private List<GisDataWriter> extraWriters = new ArrayList<>();
        private List<FieldConverter<?, ?>> extraConverters = new ArrayList<>();
        private CrsTransformer crsTransformer;
        private GlobalMappingConfig globalMappingConfig = GlobalMappingConfig.empty();
        private TempWorkspaceManager workspaceManager;
        private SecurityProperties securityProperties = new SecurityProperties();
        private List<SecurityInterceptor> extraSecurityInterceptors = new ArrayList<>();
        private DriverOptions driverOptions = DriverOptions.defaults();
        private int defaultBatchSize = 1000;
        private ErrorStrategy defaultReadErrorStrategy = ErrorStrategy.FAIL_FAST;
        private ErrorStrategy defaultWriteErrorStrategy = ErrorStrategy.FAIL_FAST;
        private int defaultMaxErrorCollect = 1000;
        private Integer defaultSourceSrid;

        public Builder addReader(GisDataReader reader) {
            if (reader != null) this.extraReaders.add(reader);
            return this;
        }

        public Builder extraReaders(List<GisDataReader> readers) {
            this.extraReaders = readers != null ? new ArrayList<>(readers) : new ArrayList<>();
            return this;
        }

        public Builder addWriter(GisDataWriter writer) {
            if (writer != null) this.extraWriters.add(writer);
            return this;
        }

        public Builder extraWriters(List<GisDataWriter> writers) {
            this.extraWriters = writers != null ? new ArrayList<>(writers) : new ArrayList<>();
            return this;
        }

        public Builder addConverter(FieldConverter<?, ?> converter) {
            if (converter != null) this.extraConverters.add(converter);
            return this;
        }

        public Builder extraConverters(List<FieldConverter<?, ?>> converters) {
            this.extraConverters = converters != null ? new ArrayList<>(converters) : new ArrayList<>();
            return this;
        }

        public Builder crsTransformer(CrsTransformer crsTransformer) {
            this.crsTransformer = crsTransformer;
            return this;
        }

        public Builder globalMappingConfig(GlobalMappingConfig globalMappingConfig) {
            this.globalMappingConfig = globalMappingConfig;
            return this;
        }

        public Builder workspaceManager(TempWorkspaceManager workspaceManager) {
            this.workspaceManager = workspaceManager;
            return this;
        }

        public Builder securityProperties(SecurityProperties securityProperties) {
            this.securityProperties = securityProperties;
            return this;
        }

        public Builder addSecurityInterceptor(SecurityInterceptor interceptor) {
            if (interceptor != null) this.extraSecurityInterceptors.add(interceptor);
            return this;
        }

        public Builder extraSecurityInterceptors(List<SecurityInterceptor> interceptors) {
            this.extraSecurityInterceptors = interceptors != null ? new ArrayList<>(interceptors) : new ArrayList<>();
            return this;
        }

        public Builder driverOptions(DriverOptions driverOptions) {
            this.driverOptions = driverOptions;
            return this;
        }

        public Builder defaultBatchSize(int defaultBatchSize) {
            this.defaultBatchSize = defaultBatchSize;
            return this;
        }

        public Builder defaultReadErrorStrategy(ErrorStrategy strategy) {
            this.defaultReadErrorStrategy = strategy;
            return this;
        }

        public Builder defaultWriteErrorStrategy(ErrorStrategy strategy) {
            this.defaultWriteErrorStrategy = strategy;
            return this;
        }

        public Builder defaultMaxErrorCollect(int maxErrorCollect) {
            this.defaultMaxErrorCollect = maxErrorCollect;
            return this;
        }

        public Builder defaultSourceSrid(Integer defaultSourceSrid) {
            this.defaultSourceSrid = defaultSourceSrid;
            return this;
        }

        public EasyGisEngine build() {
            return new EasyGisEngine(this);
        }
    }
}
