package com.yonsion.easygis.driver;

import com.yonsion.easygis.model.BoundingBox;

/**
 * 传递给 {@link GisDataReader#openLayer} 的读取请求参数（含可选的下推过滤提示）。
 */
public record DriverReadRequest(
        String layerName,
        BoundingBox spatialPushdownBBox,
        String cqlFilterHint,
        DriverOptions options
) {
}
