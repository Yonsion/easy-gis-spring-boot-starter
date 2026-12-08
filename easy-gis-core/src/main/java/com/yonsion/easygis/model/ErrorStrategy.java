package com.yonsion.easygis.model;

/**
 * 读写要素发生错误时的处理策略。
 */
public enum ErrorStrategy {
    /**
     * 遇错即停，立即抛出异常中断流程。
     */
    FAIL_FAST,
    /**
     * 跳过错行并将错误明细收集到 ProcessErrorReport 后继续执行。
     */
    SKIP_COLLECT
}
