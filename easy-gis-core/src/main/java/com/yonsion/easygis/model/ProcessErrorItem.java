package com.yonsion.easygis.model;

/**
 * 在 FAIL_FAST 或 SKIP_COLLECT 模式下记录的单条错行明细。
 */
public record ProcessErrorItem(
        String layerName,
        long rowNumber,
        String fid,
        String fieldName,
        String rawValue,
        String errorCode,
        String message
) {
    public static ProcessErrorItem of(String layerName,
                                      long rowNumber,
                                      String fid,
                                      String fieldName,
                                      Object rawValue,
                                      String errorCode,
                                      String message) {
        return new ProcessErrorItem(
                layerName,
                rowNumber,
                fid,
                fieldName,
                rawValue == null ? null : String.valueOf(rawValue),
                errorCode,
                message
        );
    }
}
