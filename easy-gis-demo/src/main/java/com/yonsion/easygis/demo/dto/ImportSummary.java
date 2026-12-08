package com.yonsion.easygis.demo.dto;

import com.yonsion.easygis.model.ReadResult;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 导入接口执行汇总 DTO，包含框架原生的 {@link ReadResult}、耗时与内存当前总量。
 */
@Schema(description = "GIS 导入结果汇总")
public record ImportSummary(
        @Schema(description = "EasyGIS 框架返回的完整 ReadResult（含成功数、过滤数、错行报告）")
        ReadResult readResult,
        @Schema(description = "本次导入耗时（毫秒）", example = "42")
        long elapsedMs,
        @Schema(description = "导入后内存仓库当前记录总数", example = "4")
        int currentStoredCount,
        @Schema(description = "本次导入记录预览（最多返回前 10 条）")
        List<?> sampleRecords
) {
}
