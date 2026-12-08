package com.yonsion.easygis.engine;

import java.util.List;

/**
 * 导出分页/分批数据供给接口，按页号从 0 递增拉取，返回 null 或空集合时表示数据拉取结束。
 */
@FunctionalInterface
public interface BatchSupplier<T> {

    List<T> nextBatch(int pageIndex);
}
