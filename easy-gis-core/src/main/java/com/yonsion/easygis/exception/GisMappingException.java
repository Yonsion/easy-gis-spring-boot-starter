package com.yonsion.easygis.exception;

public class GisMappingException extends EasyGisException {
    public GisMappingException(String message) {
        super("MAPPING_ERROR", message);
    }

    public GisMappingException(String message, Throwable cause) {
        super("MAPPING_ERROR", message, cause);
    }
}
