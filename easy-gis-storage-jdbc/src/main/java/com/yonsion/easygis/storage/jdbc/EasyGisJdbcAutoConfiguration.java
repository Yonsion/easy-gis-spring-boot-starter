package com.yonsion.easygis.storage.jdbc;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;

/**
 * 可选 {@code easy-gis-storage-jdbc} 模块 Spring Boot 自动装配：
 * 自动注册内置的 PostGIS / MySQL 8 空间 SQL 方言及方言注册表。
 */
@AutoConfiguration
@ConditionalOnClass(JdbcTemplate.class)
public class EasyGisJdbcAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public SpatialSqlDialectRegistry spatialSqlDialectRegistry(ObjectProvider<SpatialSqlDialect> customDialects) {
        List<SpatialSqlDialect> extras = customDialects.orderedStream().toList();
        return new SpatialSqlDialectRegistry(extras);
    }
}
