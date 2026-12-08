package com.yonsion.easygis.driver.filegdb;

import com.yonsion.easygis.driver.DriverOptions;
import com.yonsion.easygis.exception.GisDriverException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * GDAL CLI（ogrinfo / ogr2ogr）命令查找与受控进程执行工具。
 */
public final class GdalCliSupport {

    private GdalCliSupport() {
    }

    /**
     * 解析可执行文件路径（优先使用配置的 gdalBinDir，否则回退 PATH 环境变量）。
     */
    public static String resolveExecutable(String configuredName, DriverOptions options) {
        String base = (configuredName == null || configuredName.isBlank()) ? "ogrinfo" : configuredName;
        if (options != null && options.getGdalBinDir() != null && !options.getGdalBinDir().isBlank()) {
            Path dir = Path.of(options.getGdalBinDir());
            Path direct = dir.resolve(base);
            if (Files.isRegularFile(direct)) {
                return direct.toAbsolutePath().toString();
            }
            Path exe = dir.resolve(base + ".exe");
            if (Files.isRegularFile(exe)) {
                return exe.toAbsolutePath().toString();
            }
        }
        return base;
    }

    /**
     * 检测本机是否已安装可用的 GDAL CLI。
     */
    public static boolean isAvailable(DriverOptions options) {
        try {
            String ogrinfo = resolveExecutable(options != null ? options.getOgrinfoPath() : "ogrinfo", options);
            CommandResult result = run(List.of(ogrinfo, "--version"), Duration.ofSeconds(10));
            return result.exitCode() == 0 && result.stdout().contains("GDAL");
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 同步执行 GDAL 命令并采集标准输出与标准错误流，支持超时强杀与中断/异常兜底清理子进程。
     */
    public static CommandResult run(List<String> command, Duration timeout) {
        Duration effectiveTimeout = timeout != null ? timeout : Duration.ofMinutes(10);
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.environment().putIfAbsent("CPL_DEBUG", "OFF");
        Process process = null;
        Thread outThread = null;
        Thread errThread = null;
        try {
            process = pb.start();
            // 立即关闭不使用的 stdin 管道，避免占用 FD 或导致子进程阻塞等待输入
            closeQuietly(process.getOutputStream());

            StringBuffer stdout = new StringBuffer();
            StringBuffer stderr = new StringBuffer();

            Process startedProcess = process;
            outThread = new Thread(() -> readAll(startedProcess.getInputStream(), stdout), "gdal-stdout");
            errThread = new Thread(() -> readAll(startedProcess.getErrorStream(), stderr), "gdal-stderr");
            outThread.setDaemon(true);
            errThread.setDaemon(true);
            outThread.start();
            errThread.start();

            boolean finished = process.waitFor(effectiveTimeout.toMillis(), TimeUnit.MILLISECONDS);
            if (!finished) {
                destroyAndReap(process, outThread, errThread);
                throw new GisDriverException("GDAL 命令执行超时（" + effectiveTimeout + "）: " + String.join(" ", command));
            }
            outThread.join(5000);
            errThread.join(5000);
            return new CommandResult(process.exitValue(), stdout.toString(), stderr.toString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            destroyAndReap(process, outThread, errThread);
            throw new GisDriverException("执行 GDAL 命令被中断: " + String.join(" ", command), e);
        } catch (GisDriverException e) {
            throw e;
        } catch (Exception e) {
            destroyAndReap(process, outThread, errThread);
            throw new GisDriverException("执行 GDAL 命令失败: " + String.join(" ", command) + " -> " + e.getMessage(), e);
        } finally {
            if (process != null && process.isAlive()) {
                destroyAndReap(process, outThread, errThread);
            }
        }
    }

    static void destroyProcessTree(Process process) {
        if (process == null) {
            return;
        }
        try {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
        } catch (Exception ignored) {
        }
        process.destroyForcibly();
    }

    static void closeQuietly(java.io.Closeable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static void destroyAndReap(Process process, Thread outThread, Thread errThread) {
        if (process != null) {
            destroyProcessTree(process);
            closeQuietly(process.getOutputStream());
            closeQuietly(process.getInputStream());
            closeQuietly(process.getErrorStream());
            boolean interrupted = Thread.interrupted();
            try {
                process.waitFor(3, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                interrupted = true;
            } finally {
                if (interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        }
        joinQuietly(outThread, 1000);
        joinQuietly(errThread, 1000);
    }

    private static void joinQuietly(Thread thread, long timeoutMs) {
        if (thread == null || !thread.isAlive()) {
            return;
        }
        boolean interrupted = Thread.interrupted();
        try {
            thread.join(timeoutMs);
        } catch (InterruptedException e) {
            interrupted = true;
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static void readAll(java.io.InputStream in, StringBuffer target) {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                target.append(line).append('\n');
            }
        } catch (IOException ignored) {
        }
    }

    /**
     * GDAL 命令执行结果封装。
     */
    public record CommandResult(int exitCode, String stdout, String stderr) {
    }
}
