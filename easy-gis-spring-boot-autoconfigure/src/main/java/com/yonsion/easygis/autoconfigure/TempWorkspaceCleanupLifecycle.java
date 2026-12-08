package com.yonsion.easygis.autoconfigure;

import com.yonsion.easygis.io.TempWorkspaceManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 基于 {@link SmartLifecycle} 的孤儿临时目录定时兜底清扫器。
 * 使用轻量独立守护线程调度，无需宿主应用显式添加 {@code @EnableScheduling}。
 */
public class TempWorkspaceCleanupLifecycle implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(TempWorkspaceCleanupLifecycle.class);

    private final TempWorkspaceManager workspaceManager;
    private final Duration maxAge;
    private final Duration interval;
    private volatile boolean running = false;
    private ScheduledExecutorService scheduler;

    public TempWorkspaceCleanupLifecycle(TempWorkspaceManager workspaceManager,
                                         Duration maxAge,
                                         Duration interval) {
        this.workspaceManager = workspaceManager;
        this.maxAge = maxAge != null ? maxAge : Duration.ofHours(2);
        this.interval = (interval != null && !interval.isNegative() && !interval.isZero())
                ? interval : Duration.ofMinutes(30);
    }

    @Override
    public synchronized void start() {
        if (running) {
            return;
        }
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "easy-gis-temp-cleaner");
            t.setDaemon(true);
            return t;
        });
        long delayMs = interval.toMillis();
        scheduler.scheduleWithFixedDelay(() -> {
            try {
                workspaceManager.cleanupExpired(maxAge);
            } catch (Exception e) {
                log.warn("EasyGIS 临时目录定时清扫执行异常: {}", e.getMessage());
            }
        }, delayMs, delayMs, TimeUnit.MILLISECONDS);
        running = true;
    }

    @Override
    public synchronized void stop() {
        running = false;
        if (scheduler != null) {
            scheduler.shutdownNow();
            scheduler = null;
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}
