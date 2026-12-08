package com.yonsion.easygis.exception;

public class GisDriverException extends EasyGisException {
    public GisDriverException(String message) {
        super("DRIVER_ERROR", message);
    }

    public GisDriverException(String message, Throwable cause) {
        super("DRIVER_ERROR", message, cause);
    }
}
