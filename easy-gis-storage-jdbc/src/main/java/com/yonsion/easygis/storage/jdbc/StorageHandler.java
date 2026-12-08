package com.yonsion.easygis.storage.jdbc;

import com.yonsion.easygis.engine.BatchConsumer;
import com.yonsion.easygis.model.GisBatch;

import java.util.List;

/**
 * 可选存储扩展 SPI，继承自 {@link BatchConsumer}，可直接传入 {@code EasyGis.read(...).doRead(storageHandler)}，
 * 也方便宿主扩展 MyBatis-Plus / JPA / 自定义存储落库。
 */
public interface StorageHandler<T> extends BatchConsumer<T> {

    /**
     * 批量保存当前批次记录。
     */
    void saveBatch(String layerName, List<T> records);

    @Override
    default void accept(GisBatch<T> batch) {
        if (batch != null && !batch.isEmpty()) {
            saveBatch(batch.layerName(), batch.records());
        }
    }
}
