package com.yonsion.easygis.converter;

import com.yonsion.easygis.exception.GisConversionException;

import java.math.BigDecimal;

/**
 * 双向数值类型转换器，支持基本数值类型、包装类与 BigDecimal 互转。
 */
public class NumberFieldConverter implements FieldConverter<Object, Number> {

    public static final String NAME = "number";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public boolean supports(Class<?> javaType, Class<?> gisType) {
        if (javaType == null) {
            return false;
        }
        return Number.class.isAssignableFrom(javaType)
                || javaType == int.class
                || javaType == long.class
                || javaType == double.class
                || javaType == float.class
                || javaType == short.class
                || javaType == byte.class;
    }

    @Override
    public Number convertToJava(Object gisValue, ConversionContext context) {
        if (gisValue == null) {
            return null;
        }
        Class<?> target = context.getJavaType();
        if (gisValue instanceof String s && s.isBlank()) {
            return null;
        }
        try {
            BigDecimal bd = (gisValue instanceof BigDecimal b)
                    ? b
                    : (gisValue instanceof Number n ? new BigDecimal(n.toString()) : new BigDecimal(String.valueOf(gisValue).trim()));

            if (target == Integer.class || target == int.class) {
                return bd.intValueExact();
            }
            if (target == Long.class || target == long.class) {
                return bd.longValueExact();
            }
            if (target == Double.class || target == double.class) {
                return bd.doubleValue();
            }
            if (target == Float.class || target == float.class) {
                return bd.floatValue();
            }
            if (target == Short.class || target == short.class) {
                return bd.shortValueExact();
            }
            if (target == Byte.class || target == byte.class) {
                return bd.byteValueExact();
            }
            if (target == BigDecimal.class) {
                return bd;
            }
            return bd.doubleValue();
        } catch (RuntimeException e) {
            throw new GisConversionException(context.getGisFieldName(), gisValue,
                    "Failed to convert '" + gisValue + "' to " + (target != null ? target.getSimpleName() : "Number"), e);
        }
    }

    @Override
    public Object convertToGis(Number javaValue, ConversionContext context) {
        if (javaValue == null) {
            return null;
        }
        if (javaValue instanceof BigDecimal bd) {
            return bd.doubleValue();
        }
        return javaValue;
    }
}
