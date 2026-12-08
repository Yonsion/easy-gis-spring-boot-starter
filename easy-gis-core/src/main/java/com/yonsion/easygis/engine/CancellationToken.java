package com.yonsion.easygis.engine;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 线程安全的任务取消令牌，允许调用方在流式导入或导出过程中优雅中止任务。
 */
public final class CancellationToken {

    private final AtomicBoolean cancelled = new AtomicBoolean(false);

    public static CancellationToken create() {
        return new CancellationToken();
    }

    public void cancel() {
        cancelled.set(true);
    }

    public boolean isCancelled() {
        return cancelled.get();
    }
}
