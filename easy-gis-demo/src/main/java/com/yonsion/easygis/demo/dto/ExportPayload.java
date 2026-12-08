package com.yonsion.easygis.demo.dto;

import com.yonsion.easygis.model.WriteResult;
import org.springframework.http.MediaType;

/**
 * 内部导出产物载体，用于在返回 HTTP 文件流前将 {@link WriteResult} 统计信息写入响应头。
 */
public record ExportPayload(
        byte[] content,
        String fileName,
        MediaType mediaType,
        WriteResult writeResult,
        long elapsedMs
) {
}
