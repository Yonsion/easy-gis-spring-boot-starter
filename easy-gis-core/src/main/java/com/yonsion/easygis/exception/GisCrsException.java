package com.yonsion.easygis.exception;

public class GisCrsException extends EasyGisException {
    public GisCrsException(String message) {
        super("CRS_ERROR", message);
    }

    public GisCrsException(String message, Throwable cause) {
        super("CRS_ERROR", message, cause);
    }
}
