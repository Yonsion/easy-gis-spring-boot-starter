package com.yonsion.easygis.converter;

import java.util.Map;

/**
 * 双向内联字典转换器（如 {"1": "农用地", "2": "建设用地"}）。
 * 导入时将 GIS 编码转换为业务文本，导出时自动反向将业务文本还原为 GIS 编码。
 */
public class InlineDictionaryFieldConverter implements FieldConverter<Object, String> {

    public static final String NAME = "inlineDictionary";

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
        String key = String.valueOf(gisValue);
        Map<String, String> dict = context != null ? context.getDictionary() : Map.of();
        return dict.getOrDefault(key, key);
    }

    @Override
    public Object convertToGis(String javaValue, ConversionContext context) {
        if (javaValue == null) {
            return null;
        }
        Map<String, String> dict = context != null ? context.getDictionary() : Map.of();
        for (Map.Entry<String, String> entry : dict.entrySet()) {
            if (javaValue.equals(entry.getValue())) {
                return entry.getKey();
            }
        }
        return javaValue;
    }
}
