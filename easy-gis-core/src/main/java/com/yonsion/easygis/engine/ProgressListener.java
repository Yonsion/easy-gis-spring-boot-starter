package com.yonsion.easygis.engine;

/**
 * 流式导入/导出进度监听器。
 */
@FunctionalInterface
public interface ProgressListener {

    void onProgress(ProgressEvent event);
}
