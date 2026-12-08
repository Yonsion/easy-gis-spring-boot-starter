package com.yonsion.easygis.converter;

import com.yonsion.easygis.exception.GisConversionException;

/**
 * 双向枚举转换器（优先精确匹配枚举常量名，失败时忽略大小写兜底）。
 */
public class EnumFieldConverter implements FieldConverter<Object, Enum<?>> {

    public static final String NAME = "enum";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public boolean supports(Class<?> javaType, Class<?> gisType) {
        return javaType != null && javaType.isEnum();
    }

    @Override
    @SuppressWarnings("unchecked")
    public Enum<?> convertToJava(Object gisValue, ConversionContext context) {
        if (gisValue == null) {
            return null;
        }
        Class<?> target = context.getJavaType();
        if (target == null || !target.isEnum()) {
            throw new GisConversionException(context.getGisFieldName(), gisValue, "Target type is not an enum");
        }
        if (target.isInstance(gisValue)) {
            return (Enum<?>) gisValue;
        }
        String text = String.valueOf(gisValue).trim();
        if (text.isEmpty()) {
            return null;
        }
        Enum<?>[] constants = ((Class<? extends Enum<?>>) target).getEnumConstants();
        for (Enum<?> c : constants) {
            if (c.name().equals(text)) {
                return c;
            }
        }
        for (Enum<?> c : constants) {
            if (c.name().equalsIgnoreCase(text)) {
                return c;
            }
        }
        throw new GisConversionException(context.getGisFieldName(), gisValue,
                "No enum constant " + target.getSimpleName() + "." + text);
    }

    @Override
    public Object convertToGis(Enum<?> javaValue, ConversionContext context) {
        return javaValue != null ? javaValue.name() : null;
    }
}
