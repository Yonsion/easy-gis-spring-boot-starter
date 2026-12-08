package com.yonsion.easygis.autoconfigure;

import com.yonsion.easygis.annotation.GisField;
import com.yonsion.easygis.annotation.GisGeometry;
import com.yonsion.easygis.autoconfigure.web.EasyGisWebAutoConfiguration;
import com.yonsion.easygis.autoconfigure.web.SpringGisInputSources;
import com.yonsion.easygis.converter.ConversionContext;
import com.yonsion.easygis.converter.FieldConverter;
import com.yonsion.easygis.io.GisInputSource;
import com.yonsion.easygis.model.GisDatasetMetadata;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Point;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Spring Boot 3 自动装配上下文测试：
 * 校验属性绑定、自定义 FieldConverter SPI Bean 自动注册、无 spring-web 类路径兼容以及 MultipartFile 条件适配。
 */
class EasyGisAutoConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    EasyGisAutoConfiguration.class,
                    EasyGisWebAutoConfiguration.class
            ));

    public static class CustomConvDto {
        @GisField(value = "NAME", converter = "upperPrefix")
        private String name;
        @GisGeometry
        private Point geom;

        public String getName() { return name; }
        public Point getGeom() { return geom; }
    }

    @Configuration
    static class CustomConverterConfig {
        @Bean
        FieldConverter<Object, String> upperPrefixConverter() {
            return new FieldConverter<>() {
                @Override
                public String name() {
                    return "upperPrefix";
                }

                @Override
                public boolean supports(Class<?> javaType, Class<?> gisType) {
                    return javaType == String.class;
                }

                @Override
                public String convertToJava(Object gisValue, ConversionContext context) {
                    return gisValue == null ? null : "PREFIX_" + String.valueOf(gisValue).toUpperCase();
                }

                @Override
                public Object convertToGis(String javaValue, ConversionContext context) {
                    return javaValue;
                }
            };
        }
    }

    @Test
    void shouldAutoConfigureBeansBindPropertiesAndWireCustomConverterBean() {
        String sampleGeoJson = """
                {
                  "type": "FeatureCollection",
                  "features": [
                    {"type":"Feature","id":"1","geometry":{"type":"Point","coordinates":[113.2,23.1]},"properties":{"NAME":"demo"}}
                  ]
                }
                """;
        MockMultipartFile multipartFile = new MockMultipartFile(
                "file", "sample.geojson", "application/geo+json", sampleGeoJson.getBytes(StandardCharsets.UTF_8));

        contextRunner
                .withUserConfiguration(CustomConverterConfig.class)
                .withPropertyValues(
                        "easy-gis.read.default-batch-size=500",
                        "easy-gis.crs.force-xy=true",
                        "easy-gis.crs.default-source-srid=4490",
                        "easy-gis.security.url-ssrf-enabled=false"
                )
                .run(ctx -> {
                    assertThat(ctx).hasSingleBean(EasyGisTemplate.class);
                    assertThat(ctx).hasSingleBean(GisMetadataService.class);
                    assertThat(ctx).hasSingleBean(TempWorkspaceCleanupLifecycle.class);
                    assertThat(ctx).hasSingleBean(EasyGisWebAutoConfiguration.MultipartFileInputSourceAdapter.class);

                    EasyGisTemplate template = ctx.getBean(EasyGisTemplate.class);
                    assertThat(template.getEngine().getDefaultBatchSize()).isEqualTo(500);
                    assertThat(template.getEngine().getDefaultSourceSrid()).isEqualTo(4490);

                    // 验证 MultipartFile 适配与自定义 Spring FieldConverter 自动装配生效
                    GisInputSource src = SpringGisInputSources.fromMultipartFile(multipartFile);
                    GisDatasetMetadata meta = ctx.getBean(GisMetadataService.class).preview(src);
                    assertThat(meta.layers()).hasSize(1);

                    List<CustomConvDto> list = template.read(src, CustomConvDto.class).doReadSync();
                    assertThat(list).hasSize(1);
                    assertThat(list.get(0).getName()).isEqualTo("PREFIX_DEMO");
                });
    }

    @Test
    void shouldBootCleanlyWithoutSpringWebOnClasspath() {
        contextRunner
                .withClassLoader(new FilteredClassLoader(MultipartFile.class))
                .run(ctx -> {
                    assertThat(ctx).hasSingleBean(EasyGisTemplate.class);
                    assertThat(ctx).hasSingleBean(GisMetadataService.class);
                    assertThat(ctx).doesNotHaveBean(EasyGisWebAutoConfiguration.MultipartFileInputSourceAdapter.class);
                });
    }
}
