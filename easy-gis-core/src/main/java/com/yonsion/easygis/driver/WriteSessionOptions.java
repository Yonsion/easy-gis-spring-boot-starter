package com.yonsion.easygis.driver;

import com.yonsion.easygis.crs.CrsTransformer;
import com.yonsion.easygis.model.GisFormat;

/**
 * 写入会话级初始化参数。
 */
public record WriteSessionOptions(
        GisFormat format,
        DriverOptions driverOptions,
        CrsTransformer crsTransformer
) {
}
