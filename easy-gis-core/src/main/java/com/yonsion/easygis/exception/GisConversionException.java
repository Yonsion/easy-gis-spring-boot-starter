package com.yonsion.easygis.exception;

public class GisConversionException extends EasyGisException {
    private final String fieldName;
    private final Object rawValue;

    public GisConversionException(String fieldName, Object rawValue, String message) {
        this(fieldName, rawValue, message, null);
    }

    public GisConversionException(String fieldName, Object rawValue, String message, Throwable cause) {
        super("CONVERSION_ERROR", message, cause);
        this.fieldName = fieldName;
        this.rawValue = rawValue;
    }

    public String getFieldName() {
        return fieldName;
    }

    public Object getRawValue() {
        return rawValue;
    }
}
