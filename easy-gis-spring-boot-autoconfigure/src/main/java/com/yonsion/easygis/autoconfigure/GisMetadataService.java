package com.yonsion.easygis.autoconfigure;

import com.yonsion.easygis.io.GisInputSource;
import com.yonsion.easygis.model.GisDatasetMetadata;
import com.yonsion.easygis.model.GisFormat;

import java.nio.charset.Charset;

/**
 * 元数据预览 Spring Service 封装，方便业务方在自有 Controller 中直接注入调用。
 */
public class GisMetadataService {

    private final EasyGisTemplate template;

    public GisMetadataService(EasyGisTemplate template) {
        this.template = template;
    }

    public GisDatasetMetadata preview(GisInputSource source) {
        return template.metadata(source).preview();
    }

    public GisDatasetMetadata preview(GisInputSource source, GisFormat format, Charset charset) {
        return template.metadata(source).format(format).charset(charset).preview();
    }
}
