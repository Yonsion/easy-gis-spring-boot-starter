package com.yonsion.easygis.exception;

/**
 * EasyGIS 运行时异常基类。
 */
public class EasyGisException extends RuntimeException {

    private final String errorCode;

    public EasyGisException(String message) {
        this("EASYGIS_ERROR", message, null);
    }

    public EasyGisException(String message, Throwable cause) {
        this("EASYGIS_ERROR", message, cause);
    }

    public EasyGisException(String errorCode, String message) {
        this(errorCode, message, null);
    }

    public EasyGisException(String errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode != null ? errorCode : "EASYGIS_ERROR";
    }

    public String getErrorCode() {
        return errorCode;
    }
}
