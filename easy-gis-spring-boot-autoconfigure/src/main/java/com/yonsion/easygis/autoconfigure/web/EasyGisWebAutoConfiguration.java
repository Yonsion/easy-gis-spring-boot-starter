package com.yonsion.easygis.autoconfigure.web;

import com.yonsion.easygis.io.GisInputSource;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.web.multipart.MultipartFile;

/**
 * 可选 Spring Web 适配自动配置：仅当类路径存在 {@code MultipartFile} 时注册适配器 Bean，不暴露任何内置 Controller。
 */
@AutoConfiguration
@ConditionalOnClass(name = "org.springframework.web.multipart.MultipartFile")
public class EasyGisWebAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public MultipartFileInputSourceAdapter multipartFileInputSourceAdapter() {
        return SpringGisInputSources::fromMultipartFile;
    }

    /**
     * 函数式适配器接口，便于业务 Controller 注入使用。
     */
    @FunctionalInterface
    public interface MultipartFileInputSourceAdapter {
        GisInputSource adapt(MultipartFile file);
    }
}
