package com.yonsion.easygis.driver;

import com.yonsion.easygis.model.GisDatasetMetadata;
import com.yonsion.easygis.model.GisFormat;
import com.yonsion.easygis.model.GisRecord;

import java.nio.file.Path;

/**
 * 可插拔 GIS 数据读取驱动 SPI。
 * 宿主或扩展模块（如 GDAL JNI）可提供更高 {@link #priority()} 的实现以覆盖默认驱动。
 */
public interface GisDataReader {

    /**
     * 判断当前驱动是否支持目标格式。
     */
    boolean supports(GisFormat format);

    /**
     * 驱动优先级，数值越大优先级越高（默认驱动为 0）。
     */
    default int priority() {
        return 0;
    }

    /**
     * 读取数据集完整元数据（图层列表、几何类型、要素总数、外包范围、CRS、字段 Schema）。
     */
    GisDatasetMetadata readMetadata(Path resolvedPath, DriverOptions options);

    /**
     * 打开指定图层的流式要素迭代器。
     */
    CloseableIterator<GisRecord> openLayer(Path resolvedPath, DriverReadRequest request);
}
