package com.yonsion.easygis.driver;

import com.yonsion.easygis.io.GisOutputTarget;
import com.yonsion.easygis.model.GisRecord;

import java.nio.file.Path;
import java.util.Iterator;
import java.util.Map;

/**
 * 多图层导出写入会话，支持连续写入多个图层并在 {@link #finish(GisOutputTarget)} 统一封装输出（如自动打 Zip）。
 */
public interface GisWriteSession extends AutoCloseable {

    /**
     * 写入一个完整图层的流式要素记录。
     */
    long writeLayer(LayerWriteSchema schema, Iterator<GisRecord> records);

    /**
     * 完成所有图层写入并将产物输出到目标路径或输出流。
     *
     * @return 若目标为本地路径则返回最终文件路径，若为 OutputStream 则返回 null
     */
    Path finish(GisOutputTarget target);

    /**
     * 返回各图层的字段名映射（如 Shapefile 10 字节截断后的 原始字段名 -> 实际 DBF 字段名 对照表）。
     */
    default Map<String, Map<String, String>> fieldNameMapping() {
        return Map.of();
    }

    @Override
    void close();
}
