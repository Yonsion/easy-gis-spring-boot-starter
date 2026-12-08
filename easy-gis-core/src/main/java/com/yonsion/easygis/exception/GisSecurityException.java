package com.yonsion.easygis.exception;

public class GisSecurityException extends EasyGisException {
    public GisSecurityException(String errorCode, String message) {
        super(errorCode, message);
    }

    public GisSecurityException(String errorCode, String message, Throwable cause) {
        super(errorCode, message, cause);
    }
}
