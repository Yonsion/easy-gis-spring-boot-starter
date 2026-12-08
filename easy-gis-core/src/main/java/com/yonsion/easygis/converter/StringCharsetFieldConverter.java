package com.yonsion.easygis.converter;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * 双向字符串与字符编码转换器（支持按配置字符集执行 byte[] 编解码）。
 */
public class StringCharsetFieldConverter implements FieldConverter<Object, String> {

    public static final String NAME = "stringCharset";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public boolean supports(Class<?> javaType, Class<?> gisType) {
        return javaType == String.class;
    }

    @Override
    public String convertToJava(Object gisValue, ConversionContext context) {
        if (gisValue == null) {
            return null;
        }
        Charset charset = context != null ? context.getCharset() : StandardCharsets.UTF_8;
        if (gisValue instanceof byte[] bytes) {
            return new String(bytes, charset);
        }
        return String.valueOf(gisValue);
    }

    @Override
    public Object convertToGis(String javaValue, ConversionContext context) {
        if (javaValue == null) {
            return null;
        }
        if (context != null && context.getGisType() == byte[].class) {
            return javaValue.getBytes(context.getCharset());
        }
        return javaValue;
    }
}
