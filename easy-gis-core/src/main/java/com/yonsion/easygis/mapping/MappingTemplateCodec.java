package com.yonsion.easygis.mapping;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.dataformat.yaml.YAMLGenerator;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.yonsion.easygis.exception.GisMappingException;

/**
 * {@link MappingTemplate} 的 JSON 与 YAML 双向序列化/反序列化工具。
 */
public final class MappingTemplateCodec {

    private static final ObjectMapper JSON_MAPPER = configure(new ObjectMapper());
    private static final ObjectMapper YAML_MAPPER = configure(new ObjectMapper(
            new YAMLFactory().disable(YAMLGenerator.Feature.WRITE_DOC_START_MARKER)));

    private MappingTemplateCodec() {
    }

    private static ObjectMapper configure(ObjectMapper mapper) {
        return mapper
                .registerModule(new JavaTimeModule())
                .setSerializationInclusion(JsonInclude.Include.NON_EMPTY)
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    public static String toJson(MappingTemplate template) {
        try {
            return JSON_MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(template);
        } catch (JsonProcessingException e) {
            throw new GisMappingException("Failed to serialize MappingTemplate to JSON", e);
        }
    }

    public static MappingTemplate fromJson(String json) {
        try {
            return JSON_MAPPER.readValue(json, MappingTemplate.class);
        } catch (JsonProcessingException e) {
            throw new GisMappingException("Failed to deserialize MappingTemplate from JSON", e);
        }
    }

    public static String toYaml(MappingTemplate template) {
        try {
            return YAML_MAPPER.writeValueAsString(template);
        } catch (JsonProcessingException e) {
            throw new GisMappingException("Failed to serialize MappingTemplate to YAML", e);
        }
    }

    public static MappingTemplate fromYaml(String yaml) {
        try {
            return YAML_MAPPER.readValue(yaml, MappingTemplate.class);
        } catch (JsonProcessingException e) {
            throw new GisMappingException("Failed to deserialize MappingTemplate from YAML", e);
        }
    }
}
