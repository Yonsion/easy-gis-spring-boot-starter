package com.yonsion.easygis.demo.config;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.yonsion.easygis.converter.GeometryCodec;
import com.yonsion.easygis.model.GeometryFormat;
import org.locationtech.jts.geom.Geometry;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;

/**
 * 为 Spring Web 的 Jackson ObjectMapper 注册 JTS {@link Geometry} 的 GeoJSON 双向序列化模块，
 * 避免直接返回包含 JTS 几何字段的 POJO / Map 时出现循环引用异常。
 */
@Configuration
public class JacksonGeometryConfig {

    @Bean
    public com.fasterxml.jackson.databind.Module jtsGeometryJacksonModule() {
        SimpleModule module = new SimpleModule("EasyGisJtsGeometryModule");
        module.addSerializer(Geometry.class, new JsonSerializer<>() {
            @Override
            public void serialize(Geometry value, JsonGenerator gen, SerializerProvider serializers) throws IOException {
                GeometryCodec.writeGeoJsonGeometry(gen, value);
            }
        });
        module.addDeserializer(Geometry.class, new JsonDeserializer<>() {
            @Override
            public Geometry deserialize(JsonParser p, DeserializationContext ctxt) throws IOException {
                JsonNode node = p.getCodec().readTree(p);
                if (node == null || node.isNull()) {
                    return null;
                }
                if (node.isTextual()) {
                    return GeometryCodec.toJts(node.asText(), GeometryFormat.AUTO);
                }
                return GeometryCodec.fromGeoJsonNode(node);
            }
        });
        return module;
    }
}
