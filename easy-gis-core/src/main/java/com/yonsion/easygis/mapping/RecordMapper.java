package com.yonsion.easygis.mapping;

import com.yonsion.easygis.converter.ConversionContext;
import com.yonsion.easygis.converter.ConversionDirection;
import com.yonsion.easygis.converter.FieldConverter;
import com.yonsion.easygis.converter.FieldConverterRegistry;
import com.yonsion.easygis.converter.GeometryCodec;
import com.yonsion.easygis.converter.InlineDictionaryFieldConverter;
import com.yonsion.easygis.exception.GisConversionException;
import com.yonsion.easygis.exception.GisMappingException;
import com.yonsion.easygis.model.CrsInfo;
import com.yonsion.easygis.model.GeometryFormat;
import com.yonsion.easygis.model.GisRecord;
import org.locationtech.jts.geom.Geometry;

import java.lang.reflect.Constructor;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 双向记录映射器：负责在驱动无关的 {@link GisRecord} 与强类型 POJO 或动态 {@code Map<String, Object>} 之间互转。
 */
public class RecordMapper {

    private final FieldConverterRegistry converterRegistry;

    public RecordMapper(FieldConverterRegistry converterRegistry) {
        this.converterRegistry = converterRegistry != null ? converterRegistry : new FieldConverterRegistry();
    }

    @SuppressWarnings("unchecked")
    public <T> T toJava(GisRecord record,
                        ResolvedLayerMapping mapping,
                        Charset charset) {
        if (mapping.mapMode()) {
            return (T) toMap(record, mapping, charset);
        }
        return (T) toPojo(record, mapping, charset);
    }

    private Map<String, Object> toMap(GisRecord record,
                                      ResolvedLayerMapping mapping,
                                      Charset charset) {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Object> sourceAttrs = record.getAttributes();

        if (!mapping.attributeFields().isEmpty()) {
            for (ResolvedFieldMapping field : mapping.attributeFields()) {
                Object rawVal = resolveSourceAttribute(sourceAttrs, field);
                Object converted = convertToJava(rawVal, field, mapping.layerName(), charset);
                result.put(field.javaProperty(), converted);
            }
        } else {
            // 未显式配置映射规则时保留全部原始属性
            result.putAll(sourceAttrs);
        }

        ResolvedFieldMapping geomField = mapping.geometryField();
        if (geomField != null && record.getGeometry() != null) {
            Object geomVal = GeometryCodec.fromJts(record.getGeometry(), geomField.javaType(), geomField.geometryFormat());
            result.put(geomField.javaProperty(), geomVal);
        }
        return result;
    }

    private Object toPojo(GisRecord record,
                          ResolvedLayerMapping mapping,
                          Charset charset) {
        Object instance = instantiatePojo(mapping.targetType());
        Map<String, Object> sourceAttrs = record.getAttributes();

        for (ResolvedFieldMapping field : mapping.attributeFields()) {
            Object rawVal = resolveSourceAttribute(sourceAttrs, field);
            if (rawVal == null) {
                continue;
            }
            Object converted = convertToJava(rawVal, field, mapping.layerName(), charset);
            setFieldValue(instance, field, converted);
        }

        ResolvedFieldMapping geomField = mapping.geometryField();
        if (geomField != null && record.getGeometry() != null) {
            Object geomVal = convertGeometryToJava(record.getGeometry(), geomField, mapping.layerName(), charset);
            setFieldValue(instance, geomField, geomVal);
        }
        return instance;
    }

    public GisRecord toGis(Object item,
                           long rowNumber,
                           ResolvedLayerMapping mapping,
                           Integer sourceSrid,
                           Charset charset) {
        if (item == null) {
            throw new GisMappingException("导出记录不能为空，行号: " + rowNumber);
        }
        if (mapping.mapMode()) {
            return fromMap((Map<?, ?>) item, rowNumber, mapping, sourceSrid, charset);
        }
        return fromPojo(item, rowNumber, mapping, sourceSrid, charset);
    }

    private GisRecord fromMap(Map<?, ?> map,
                              long rowNumber,
                              ResolvedLayerMapping mapping,
                              Integer sourceSrid,
                              Charset charset) {
        Map<String, Object> attrs = new LinkedHashMap<>();
        Geometry geometry = null;
        ResolvedFieldMapping geomField = mapping.geometryField();

        if (!mapping.attributeFields().isEmpty()) {
            for (ResolvedFieldMapping field : mapping.attributeFields()) {
                Object raw = map.get(field.javaProperty());
                Object gisVal = convertToGis(raw, field, mapping.layerName(), charset);
                attrs.put(field.gisField(), gisVal);
            }
        } else {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String key = String.valueOf(entry.getKey());
                Object val = entry.getValue();
                if (geomField != null && isGeometryKey(key, geomField)) {
                    geometry = GeometryCodec.toJts(val, geomField.geometryFormat());
                } else if (val instanceof Geometry g && geometry == null) {
                    geometry = g;
                } else {
                    attrs.put(key, val);
                }
            }
        }

        if (geometry == null && geomField != null) {
            Object rawGeom = map.get(geomField.javaProperty());
            if (rawGeom == null) {
                for (String alias : geomField.aliases()) {
                    if (map.containsKey(alias)) {
                        rawGeom = map.get(alias);
                        break;
                    }
                }
            }
            if (rawGeom != null) {
                geometry = convertGeometryToGis(rawGeom, geomField, mapping.layerName(), sourceSrid, charset);
            }
        }

        CrsInfo crs = resolveExportCrs(geometry, sourceSrid, mapping);
        return new GisRecord(mapping.layerName(), String.valueOf(rowNumber), rowNumber, geometry, attrs, crs);
    }

    private GisRecord fromPojo(Object pojo,
                               long rowNumber,
                               ResolvedLayerMapping mapping,
                               Integer sourceSrid,
                               Charset charset) {
        Map<String, Object> attrs = new LinkedHashMap<>();
        for (ResolvedFieldMapping field : mapping.attributeFields()) {
            Object javaVal = getFieldValue(pojo, field);
            Object gisVal = convertToGis(javaVal, field, mapping.layerName(), charset);
            attrs.put(field.gisField(), gisVal);
        }

        Geometry geometry = null;
        ResolvedFieldMapping geomField = mapping.geometryField();
        if (geomField != null) {
            Object rawGeom = getFieldValue(pojo, geomField);
            if (rawGeom != null) {
                geometry = convertGeometryToGis(rawGeom, geomField, mapping.layerName(), sourceSrid, charset);
            }
        }

        CrsInfo crs = resolveExportCrs(geometry, sourceSrid, mapping);
        return new GisRecord(mapping.layerName(), String.valueOf(rowNumber), rowNumber, geometry, attrs, crs);
    }

    private CrsInfo resolveExportCrs(Geometry geometry, Integer explicitSourceSrid, ResolvedLayerMapping mapping) {
        if (explicitSourceSrid != null && explicitSourceSrid > 0) {
            return CrsInfo.ofSrid(explicitSourceSrid);
        }
        if (geometry != null && geometry.getSRID() > 0) {
            return CrsInfo.ofSrid(geometry.getSRID());
        }
        if (mapping.geometryField() != null && mapping.geometryField().geometrySrid() != null
                && mapping.geometryField().geometrySrid() > 0) {
            return CrsInfo.ofSrid(mapping.geometryField().geometrySrid());
        }
        if (mapping.defaultSourceSrid() != null && mapping.defaultSourceSrid() > 0) {
            return CrsInfo.ofSrid(mapping.defaultSourceSrid());
        }
        return CrsInfo.unknown();
    }

    private boolean isGeometryKey(String key, ResolvedFieldMapping geomField) {
        if (key.equalsIgnoreCase(geomField.javaProperty()) || key.equalsIgnoreCase(geomField.gisField())) {
            return true;
        }
        for (String alias : geomField.aliases()) {
            if (key.equalsIgnoreCase(alias)) {
                return true;
            }
        }
        return false;
    }

    private Object resolveSourceAttribute(Map<String, Object> sourceAttrs, ResolvedFieldMapping field) {
        if (sourceAttrs.isEmpty()) {
            return null;
        }
        // 按显式 GIS 字段名 -> 别名列表 -> Java 属性名顺序匹配
        List<String> probes = new ArrayList<>();
        if (field.gisField() != null && !field.gisField().isBlank()) {
            probes.add(field.gisField());
        }
        probes.addAll(field.aliases());
        if (field.javaProperty() != null && !field.javaProperty().isBlank()) {
            probes.add(field.javaProperty());
        }
        for (String probe : probes) {
            Optional<String> matchedKey = NameMatcher.match(probe, sourceAttrs.keySet());
            if (matchedKey.isPresent()) {
                return sourceAttrs.get(matchedKey.get());
            }
        }
        return null;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Object convertToJava(Object rawVal,
                                 ResolvedFieldMapping field,
                                 String layerName,
                                 Charset charset) {
        if (rawVal == null) {
            return null;
        }
        ConversionContext ctx = ConversionContext.builder()
                .layerName(layerName)
                .gisFieldName(field.gisField())
                .javaPropertyName(field.javaProperty())
                .javaType(field.javaType())
                .gisType(rawVal.getClass())
                .format(field.format())
                .charset(charset)
                .dictionary(field.dictionary())
                .geometryFormat(field.geometryFormat())
                .direction(ConversionDirection.TO_JAVA)
                .build();

        // 1. 若配置了命名转换器，优先使用
        if (field.converterName() != null && !field.converterName().isBlank()) {
            FieldConverter converter = converterRegistry.findByName(field.converterName())
                    .orElseThrow(() -> new GisConversionException(field.gisField(), rawVal,
                            "未找到指定名称的 FieldConverter: " + field.converterName()));
            return converter.convertToJava(rawVal, ctx);
        }

        // 2. 若配置了内联字典，优先做字典映射
        Object workingVal = rawVal;
        if (!field.dictionary().isEmpty()) {
            FieldConverter dictConverter = converterRegistry.findByName(InlineDictionaryFieldConverter.NAME).orElseThrow();
            workingVal = dictConverter.convertToJava(workingVal, ctx);
        }

        // 3. 若目标类型为 Object 或已兼容，直接返回
        if (field.javaType() == null || field.javaType() == Object.class || field.javaType().isInstance(workingVal)) {
            return workingVal;
        }

        // 4. 按类型对自动查找内置/自定义转换器
        Optional<FieldConverter<?, ?>> found = converterRegistry.findForTypes(field.javaType(), workingVal.getClass());
        if (found.isPresent()) {
            return ((FieldConverter) found.get()).convertToJava(workingVal, ctx);
        }
        throw new GisConversionException(field.gisField(), rawVal,
                "无法将类型 " + workingVal.getClass().getSimpleName() + " 转换为目标类型 " + field.javaType().getSimpleName());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Object convertToGis(Object javaVal,
                                ResolvedFieldMapping field,
                                String layerName,
                                Charset charset) {
        if (javaVal == null) {
            return null;
        }
        ConversionContext ctx = ConversionContext.builder()
                .layerName(layerName)
                .gisFieldName(field.gisField())
                .javaPropertyName(field.javaProperty())
                .javaType(field.javaType())
                .gisType(Object.class)
                .format(field.format())
                .charset(charset)
                .dictionary(field.dictionary())
                .geometryFormat(field.geometryFormat())
                .direction(ConversionDirection.TO_GIS)
                .build();

        if (field.converterName() != null && !field.converterName().isBlank()) {
            FieldConverter converter = converterRegistry.findByName(field.converterName())
                    .orElseThrow(() -> new GisConversionException(field.gisField(), javaVal,
                            "未找到指定名称的 FieldConverter: " + field.converterName()));
            return converter.convertToGis(javaVal, ctx);
        }

        if (!field.dictionary().isEmpty()) {
            FieldConverter dictConverter = converterRegistry.findByName(InlineDictionaryFieldConverter.NAME).orElseThrow();
            return dictConverter.convertToGis(String.valueOf(javaVal), ctx);
        }

        Optional<FieldConverter<?, ?>> found = converterRegistry.findForTypes(javaVal.getClass(), Object.class);
        if (found.isPresent()) {
            return ((FieldConverter) found.get()).convertToGis(javaVal, ctx);
        }
        return javaVal;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Object convertGeometryToJava(Geometry geometry,
                                         ResolvedFieldMapping geomField,
                                         String layerName,
                                         Charset charset) {
        if (geomField.converterName() != null && !geomField.converterName().isBlank()) {
            FieldConverter converter = converterRegistry.findByName(geomField.converterName())
                    .orElseThrow(() -> new GisConversionException(geomField.gisField(), geometry.getGeometryType(),
                            "未找到指定名称的几何 FieldConverter: " + geomField.converterName()));
            ConversionContext ctx = ConversionContext.builder()
                    .layerName(layerName)
                    .gisFieldName(geomField.gisField())
                    .javaPropertyName(geomField.javaProperty())
                    .javaType(geomField.javaType())
                    .gisType(geometry.getClass())
                    .charset(charset)
                    .geometryFormat(geomField.geometryFormat())
                    .srid(geomField.geometrySrid())
                    .direction(ConversionDirection.TO_JAVA)
                    .build();
            return converter.convertToJava(geometry, ctx);
        }
        return GeometryCodec.fromJts(geometry, geomField.javaType(), geomField.geometryFormat());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Geometry convertGeometryToGis(Object rawGeom,
                                          ResolvedFieldMapping geomField,
                                          String layerName,
                                          Integer sourceSrid,
                                          Charset charset) {
        Geometry jts;
        if (geomField.converterName() != null && !geomField.converterName().isBlank()) {
            FieldConverter converter = converterRegistry.findByName(geomField.converterName())
                    .orElseThrow(() -> new GisConversionException(geomField.gisField(), rawGeom,
                            "未找到指定名称的几何 FieldConverter: " + geomField.converterName()));
            ConversionContext ctx = ConversionContext.builder()
                    .layerName(layerName)
                    .gisFieldName(geomField.gisField())
                    .javaPropertyName(geomField.javaProperty())
                    .javaType(geomField.javaType())
                    .gisType(Geometry.class)
                    .charset(charset)
                    .geometryFormat(geomField.geometryFormat())
                    .srid(sourceSrid != null ? sourceSrid : geomField.geometrySrid())
                    .direction(ConversionDirection.TO_GIS)
                    .build();
            Object converted = converter.convertToGis(rawGeom, ctx);
            jts = GeometryCodec.toJts(converted, GeometryFormat.AUTO);
        } else {
            jts = GeometryCodec.toJts(rawGeom, geomField.geometryFormat());
        }
        if (jts != null && jts.getSRID() <= 0) {
            if (sourceSrid != null && sourceSrid > 0) {
                jts.setSRID(sourceSrid);
            } else if (geomField.geometrySrid() != null && geomField.geometrySrid() > 0) {
                jts.setSRID(geomField.geometrySrid());
            }
        }
        return jts;
    }

    private Object instantiatePojo(Class<?> clazz) {
        try {
            Constructor<?> ctor = clazz.getDeclaredConstructor();
            ctor.setAccessible(true);
            return ctor.newInstance();
        } catch (Exception e) {
            throw new GisMappingException("实例化 POJO 失败（需提供无参构造方法）: " + clazz.getName(), e);
        }
    }

    private void setFieldValue(Object instance, ResolvedFieldMapping field, Object value) {
        try {
            if (value == null && field.javaField().getType().isPrimitive()) {
                return;
            }
            field.javaField().set(instance, value);
        } catch (Exception e) {
            throw new GisConversionException(field.gisField(), value,
                    "给字段 " + field.javaProperty() + " 赋值失败: " + e.getMessage(), e);
        }
    }

    private Object getFieldValue(Object instance, ResolvedFieldMapping field) {
        try {
            return field.javaField().get(instance);
        } catch (Exception e) {
            throw new GisMappingException("读取字段 " + field.javaProperty() + " 失败: " + e.getMessage(), e);
        }
    }
}
