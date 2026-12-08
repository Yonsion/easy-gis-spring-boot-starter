package com.yonsion.easygis.engine;

import com.yonsion.easygis.model.GisBatch;

/**
 * 导入分批消费回调接口。每批数据回调执行完成后引擎再继续读取下一批。
 */
@FunctionalInterface
public interface BatchConsumer<T> {

    void accept(GisBatch<T> batch);
}
