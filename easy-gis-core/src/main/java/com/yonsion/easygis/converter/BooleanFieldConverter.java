package com.yonsion.easygis.converter;

import com.yonsion.easygis.exception.GisConversionException;

import java.util.Locale;

/**
 * 双向布尔转换器，兼容 true/false、1/0、Y/N、是/否。
 */
public class BooleanFieldConverter implements FieldConverter<Object, Boolean> {

    public static final String NAME = "boolean";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public boolean supports(Class<?> javaType, Class<?> gisType) {
        return javaType == Boolean.class || javaType == boolean.class;
    }

    @Override
    public Boolean convertToJava(Object gisValue, ConversionContext context) {
        if (gisValue == null) {
            return null;
        }
        if (gisValue instanceof Boolean b) {
            return b;
        }
        if (gisValue instanceof Number n) {
            return n.intValue() != 0;
        }
        String text = String.valueOf(gisValue).trim().toLowerCase(Locale.ROOT);
        if (text.isEmpty()) {
            return null;
        }
        return switch (text) {
            case "true", "1", "y", "yes", "t", "是" -> Boolean.TRUE;
            case "false", "0", "n", "no", "f", "否" -> Boolean.FALSE;
            default -> throw new GisConversionException(context.getGisFieldName(), gisValue,
                    "Cannot parse boolean value: " + gisValue);
        };
    }

    @Override
    public Object convertToGis(Boolean javaValue, ConversionContext context) {
        return javaValue;
    }
}
