package com.yonsion.easygis.demo.converter;

import com.yonsion.easygis.converter.ConversionContext;
import com.yonsion.easygis.converter.FieldConverter;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * 自定义双向 {@link FieldConverter} SPI 示例：
 * 声明为 Spring Bean 后由 {@code EasyGisAutoConfiguration} 自动装配至 {@code EasyGisEngine}，
 * 可通过 {@code @GisField(converter = "upperTrim")} 或 {@code MappingTemplate} 按名称调用。
 * 作用：在导入与导出时自动去除首尾空白并转为大写行政区/站号编码。
 */
@Component
public class UpperTrimStringConverter implements FieldConverter<Object, String> {

    public static final String NAME = "upperTrim";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public boolean supports(Class<?> javaType, Class<?> gisType) {
        return false;
    }

    @Override
    public String convertToJava(Object gisValue, ConversionContext context) {
        if (gisValue == null) {
            return null;
        }
        String normalized = String.valueOf(gisValue).trim();
        return normalized.isEmpty() ? null : normalized.toUpperCase(Locale.ROOT);
    }

    @Override
    public Object convertToGis(String javaValue, ConversionContext context) {
        if (javaValue == null) {
            return null;
        }
        String normalized = javaValue.trim();
        return normalized.isEmpty() ? null : normalized.toUpperCase(Locale.ROOT);
    }
}
