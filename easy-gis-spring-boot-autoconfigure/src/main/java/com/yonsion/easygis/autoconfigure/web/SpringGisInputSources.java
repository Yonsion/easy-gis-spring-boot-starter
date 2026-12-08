package com.yonsion.easygis.autoconfigure.web;

import com.yonsion.easygis.io.GisInputSource;
import com.yonsion.easygis.model.GisFormat;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

/**
 * Spring Web {@link MultipartFile} 到 {@link GisInputSource} 的可选适配器工具。
 * 仅在类路径存在 {@code spring-web} 时按需使用，不向 {@code easy-gis-core} 泄漏任何 Web 依赖。
 */
public final class SpringGisInputSources {

    private SpringGisInputSources() {
    }

    public static GisInputSource fromMultipartFile(MultipartFile file) {
        return fromMultipartFile(file, GisFormat.AUTO);
    }

    public static GisInputSource fromMultipartFile(MultipartFile file, GisFormat formatHint) {
        Objects.requireNonNull(file, "MultipartFile 不能为空");
        String original = file.getOriginalFilename();
        String effectiveName = (original != null && !original.isBlank()) ? original : file.getName();
        return new GisInputSource() {
            @Override
            public String name() {
                return effectiveName;
            }

            @Override
            public SourceType sourceType() {
                return SourceType.MULTIPART;
            }

            @Override
            public GisFormat formatHint() {
                return formatHint != null ? formatHint : GisFormat.AUTO;
            }

            @Override
            public long contentLength() {
                return file.getSize();
            }

            @Override
            public InputStream openStream() throws IOException {
                return file.getInputStream();
            }
        };
    }
}
