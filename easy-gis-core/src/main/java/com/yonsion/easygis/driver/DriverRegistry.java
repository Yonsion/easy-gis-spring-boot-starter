package com.yonsion.easygis.driver;

import com.yonsion.easygis.exception.GisDriverException;
import com.yonsion.easygis.model.GisFormat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 读写驱动 SPI 注册表，按 {@code priority} 降序匹配支持目标格式的最高优先级驱动。
 */
public class DriverRegistry {

    private final List<GisDataReader> readers = new ArrayList<>();
    private final List<GisDataWriter> writers = new ArrayList<>();

    public DriverRegistry(List<GisDataReader> readers, List<GisDataWriter> writers) {
        if (readers != null) {
            this.readers.addAll(readers);
        }
        if (writers != null) {
            this.writers.addAll(writers);
        }
        sort();
    }

    public void registerReader(GisDataReader reader) {
        if (reader != null) {
            readers.add(reader);
            sort();
        }
    }

    public void registerWriter(GisDataWriter writer) {
        if (writer != null) {
            writers.add(writer);
            sort();
        }
    }

    public GisDataReader getReader(GisFormat format) {
        return readers.stream()
                .filter(r -> r.supports(format))
                .findFirst()
                .orElseThrow(() -> new GisDriverException("未找到支持格式 " + format + " 的 GisDataReader 驱动"));
    }

    public GisDataWriter getWriter(GisFormat format) {
        return writers.stream()
                .filter(w -> w.supports(format))
                .findFirst()
                .orElseThrow(() -> new GisDriverException("未找到支持格式 " + format + " 的 GisDataWriter 驱动"));
    }

    private void sort() {
        readers.sort(Comparator.comparingInt(GisDataReader::priority).reversed());
        writers.sort(Comparator.comparingInt(GisDataWriter::priority).reversed());
    }
}
