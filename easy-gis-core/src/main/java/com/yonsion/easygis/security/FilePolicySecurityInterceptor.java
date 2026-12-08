package com.yonsion.easygis.security;

import com.yonsion.easygis.exception.GisSecurityException;
import com.yonsion.easygis.io.GisInputSource;
import com.yonsion.easygis.model.GisFormat;

import java.util.Locale;

/**
 * 文件体积上限及后缀/格式白名单拦截器（默认关闭）。
 */
public class FilePolicySecurityInterceptor implements SecurityInterceptor {

    private final SecurityProperties properties;

    public FilePolicySecurityInterceptor(SecurityProperties properties) {
        this.properties = properties;
    }

    @Override
    public int order() {
        return -90;
    }

    @Override
    public void validateInputSource(GisInputSource source) {
        if (!properties.isFilePolicyEnabled() || source == null) {
            return;
        }
        long length = source.contentLength();
        if (length >= 0 && properties.getMaxFileSizeBytes() > 0 && length > properties.getMaxFileSizeBytes()) {
            throw new GisSecurityException("SECURITY_FILE_SIZE",
                    "Input size " + length + " exceeds maxFileSizeBytes " + properties.getMaxFileSizeBytes());
        }
        if (!properties.getAllowedExtensions().isEmpty()) {
            String ext = extractExtension(source.name());
            boolean allowed = properties.getAllowedExtensions().stream()
                    .map(e -> e.startsWith(".") ? e.substring(1) : e)
                    .anyMatch(e -> e.equalsIgnoreCase(ext));
            if (!allowed) {
                throw new GisSecurityException("SECURITY_FILE_EXTENSION",
                        "Disallowed input extension '" + ext + "' for " + source.name());
            }
        }
        if (!properties.getAllowedFormats().isEmpty()
                && source.formatHint() != null
                && source.formatHint() != GisFormat.AUTO
                && !properties.getAllowedFormats().contains(source.formatHint())) {
            throw new GisSecurityException("SECURITY_FILE_FORMAT",
                    "Disallowed GIS format: " + source.formatHint());
        }
    }

    private String extractExtension(String name) {
        if (name == null) {
            return "";
        }
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return "";
        }
        return name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
