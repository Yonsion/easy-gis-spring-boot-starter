package com.yonsion.easygis.security;

import com.yonsion.easygis.io.GisInputSource;

import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 按 {@code order} 顺序执行的安全拦截器组合链。
 */
public class SecurityInterceptorChain {

    private final List<SecurityInterceptor> interceptors;

    public SecurityInterceptorChain(List<SecurityInterceptor> interceptors) {
        List<SecurityInterceptor> sorted = new ArrayList<>(interceptors != null ? interceptors : List.of());
        sorted.sort(Comparator.comparingInt(SecurityInterceptor::order));
        this.interceptors = List.copyOf(sorted);
    }

    public static SecurityInterceptorChain empty() {
        return new SecurityInterceptorChain(List.of());
    }

    public List<SecurityInterceptor> getInterceptors() {
        return interceptors;
    }

    public void validateInputSource(GisInputSource source) {
        for (SecurityInterceptor interceptor : interceptors) {
            interceptor.validateInputSource(source);
        }
    }

    public void validateUrl(URI uri) {
        for (SecurityInterceptor interceptor : interceptors) {
            interceptor.validateUrl(uri);
        }
    }

    public void validateZipEntry(String entryName,
                                 long compressedSize,
                                 long uncompressedSize,
                                 long cumulativeUncompressedSize,
                                 int entryCount,
                                 Path targetDir,
                                 Path resolvedPath) {
        for (SecurityInterceptor interceptor : interceptors) {
            interceptor.validateZipEntry(entryName, compressedSize, uncompressedSize,
                    cumulativeUncompressedSize, entryCount, targetDir, resolvedPath);
        }
    }

    public void validateDiskQuota(Path tempRootDir, long estimatedNeededBytes) {
        for (SecurityInterceptor interceptor : interceptors) {
            interceptor.validateDiskQuota(tempRootDir, estimatedNeededBytes);
        }
    }
}
