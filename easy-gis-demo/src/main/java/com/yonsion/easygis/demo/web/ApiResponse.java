package com.yonsion.easygis.demo.web;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

/**
 * 统一 JSON 响应包装类。
 */
@Schema(description = "统一响应结构")
public record ApiResponse<T>(
        @Schema(description = "业务状态码，0 表示成功，非 0 表示失败", example = "0")
        int code,
        @Schema(description = "响应消息", example = "OK")
        String message,
        @Schema(description = "业务数据载荷")
        T data,
        @Schema(description = "响应时间戳（UTC）")
        Instant timestamp
) {

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(0, "OK", data, Instant.now());
    }

    public static <T> ApiResponse<T> ok(String message, T data) {
        return new ApiResponse<>(0, message, data, Instant.now());
    }

    public static <T> ApiResponse<T> error(int code, String message) {
        return new ApiResponse<>(code, message, null, Instant.now());
    }
}
