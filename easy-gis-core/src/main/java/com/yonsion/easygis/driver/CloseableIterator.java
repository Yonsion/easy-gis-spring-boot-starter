package com.yonsion.easygis.driver;

import java.util.Iterator;

/**
 * 可关闭的流式要素迭代器，驱动实现需在 {@link #close()} 中释放文件句柄或子进程。
 */
public interface CloseableIterator<T> extends Iterator<T>, AutoCloseable {

    @Override
    void close();
}
