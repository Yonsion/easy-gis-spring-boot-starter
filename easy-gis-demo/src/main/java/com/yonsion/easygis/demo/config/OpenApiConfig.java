package com.yonsion.easygis.demo.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger / OpenAPI 3 文档元信息配置。
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI easyGisDemoOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("EasyGIS Spring Boot Starter 联调测试 API")
                        .version("0.1.0-SNAPSHOT")
                        .description("""
                                演示与测试 easy-gis-spring-boot-starter 的完整双向 GIS 导入导出能力：
                                - 元数据预览（图层、CRS、外包框、字段 Schema）
                                - 强类型 POJO 导入/导出（注解映射、内联字典、日期格式、自定义 FieldConverter SPI、SHP 10 字节字段名治理、CRS 转换、ECQL/BBox 过滤、错行收集报告）
                                - 动态 Map + MappingTemplate（JSON 模板双向映射）
                                - 多图层联合导出（地块 Polygon + 监测点 WKT Point）
                                - 五格式互通直转（GeoJSON / Shapefile / GeoPackage / FileGDB / Personal GDB .mdb）
                                """)
                        .contact(new Contact().name("EasyGIS Demo")));
    }
}
