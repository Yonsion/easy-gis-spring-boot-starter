package com.yonsion.easygis.driver;

import com.yonsion.easygis.model.GisFormat;

import java.nio.file.Path;

/**
 * 可插拔 GIS 数据写出驱动 SPI。
 */
public interface GisDataWriter {

    boolean supports(GisFormat format);

    /**
     * 驱动优先级，数值越大优先级越高（默认驱动为 0）。
     */
    default int priority() {
        return 0;
    }

    /**
     * 在隔离临时工作目录中打开一个新的多图层写入会话。
     */
    GisWriteSession openSession(Path workDir, WriteSessionOptions options);
}
