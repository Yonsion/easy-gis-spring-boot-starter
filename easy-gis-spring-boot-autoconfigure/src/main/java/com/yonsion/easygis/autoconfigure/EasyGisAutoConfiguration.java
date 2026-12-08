package com.yonsion.easygis.autoconfigure;

import com.yonsion.easygis.converter.FieldConverter;
import com.yonsion.easygis.crs.CrsTransformer;
import com.yonsion.easygis.crs.GeoToolsCrsTransformer;
import com.yonsion.easygis.driver.DriverOptions;
import com.yonsion.easygis.driver.GisDataReader;
import com.yonsion.easygis.driver.GisDataWriter;
import com.yonsion.easygis.engine.EasyGisEngine;
import com.yonsion.easygis.io.TempWorkspaceManager;
import com.yonsion.easygis.mapping.GlobalMappingConfig;
import com.yonsion.easygis.security.SecurityInterceptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

/**
 * EasyGIS Spring Boot 3 核心自动装配类。
 * 自动收集容器中所有自定义 SPI Bean 并装配 {@link EasyGisEngine}、{@link EasyGisTemplate} 与 {@link GisMetadataService}。
 */
@AutoConfiguration
@EnableConfigurationProperties(EasyGisProperties.class)
public class EasyGisAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public CrsTransformer easyGisCrsTransformer(EasyGisProperties properties) {
        return new GeoToolsCrsTransformer(
                properties.getCrs().isForceXy(),
                properties.getCrs().isLenient()
        );
    }

    @Bean
    @ConditionalOnMissingBean
    public TempWorkspaceManager easyGisTempWorkspaceManager(EasyGisProperties properties) {
        String dir = properties.getTempDir();
        Path root = (dir != null && !dir.isBlank()) ? Path.of(dir) : null;
        return new TempWorkspaceManager(root);
    }

    @Bean
    @ConditionalOnMissingBean
    public EasyGisEngine easyGisEngine(EasyGisProperties properties,
                                       CrsTransformer crsTransformer,
                                       TempWorkspaceManager workspaceManager,
                                       ObjectProvider<GisDataReader> extraReaders,
                                       ObjectProvider<GisDataWriter> extraWriters,
                                       ObjectProvider<FieldConverter<?, ?>> extraConverters,
                                       ObjectProvider<SecurityInterceptor> extraSecurityInterceptors) {
        GlobalMappingConfig globalMapping = new GlobalMappingConfig();
        globalMapping.setLayers(properties.getMappings());

        Charset defaultCharset = resolveCharset(properties.getRead().getDefaultCharset());
        DriverOptions driverOptions = DriverOptions.builder()
                .charset(defaultCharset)
                .gdalBinDir(properties.getGdal().getBinDir())
                .ogrinfoPath(properties.getGdal().getOgrinfoPath())
                .ogr2ogrPath(properties.getGdal().getOgr2ogrPath())
                .commandTimeout(properties.getGdal().getCommandTimeout())
                .shpFieldNameStrategy(properties.getWrite().getShpFieldNameStrategy())
                .mdbExperimentalWriteEnabled(properties.getWrite().isMdbExperimentalWriteEnabled())
                .build();

        List<GisDataReader> readers = extraReaders.orderedStream().toList();
        List<GisDataWriter> writers = extraWriters.orderedStream().toList();
        List<FieldConverter<?, ?>> converters = extraConverters.orderedStream().toList();
        List<SecurityInterceptor> interceptors = extraSecurityInterceptors.orderedStream().toList();

        return EasyGisEngine.builder()
                .crsTransformer(crsTransformer)
                .workspaceManager(workspaceManager)
                .globalMappingConfig(globalMapping)
                .securityProperties(properties.getSecurity())
                .driverOptions(driverOptions)
                .defaultBatchSize(properties.getRead().getDefaultBatchSize())
                .defaultReadErrorStrategy(properties.getRead().getErrorStrategy())
                .defaultWriteErrorStrategy(properties.getWrite().getErrorStrategy())
                .defaultMaxErrorCollect(properties.getRead().getMaxErrorCollect())
                .defaultSourceSrid(properties.getCrs().getDefaultSourceSrid())
                .extraReaders(readers)
                .extraWriters(writers)
                .extraConverters(converters)
                .extraSecurityInterceptors(interceptors)
                .build();
    }

    @Bean
    @ConditionalOnMissingBean
    public EasyGisTemplate easyGisTemplate(EasyGisEngine engine) {
        return new EasyGisTemplate(engine);
    }

    @Bean
    @ConditionalOnMissingBean
    public GisMetadataService gisMetadataService(EasyGisTemplate template) {
        return new GisMetadataService(template);
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "easy-gis.temp-cleanup", name = "enabled", havingValue = "true", matchIfMissing = true)
    public TempWorkspaceCleanupLifecycle easyGisTempWorkspaceCleanupLifecycle(
            TempWorkspaceManager workspaceManager,
            EasyGisProperties properties) {
        return new TempWorkspaceCleanupLifecycle(
                workspaceManager,
                properties.getTempCleanup().getMaxAge(),
                properties.getTempCleanup().getInterval()
        );
    }

    private Charset resolveCharset(String name) {
        if (name == null || name.isBlank()) {
            return StandardCharsets.UTF_8;
        }
        return Charset.forName(name);
    }
}
