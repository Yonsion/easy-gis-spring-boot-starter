package com.yonsion.easygis.mapping;

import com.yonsion.easygis.annotation.GisField;
import com.yonsion.easygis.annotation.GisGeometry;
import com.yonsion.easygis.annotation.GisId;
import com.yonsion.easygis.annotation.GisIgnore;
import com.yonsion.easygis.annotation.GisTable;
import com.yonsion.easygis.model.GeometryFormat;
import org.locationtech.jts.geom.Geometry;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 双向四级映射解析器，严格按以下优先级由高到低合并：
 * 1. 运行时显式传入映射（前端拖拽 MappingConfig / 导入导出模板 MappingTemplate）
 * 2. 编译期注解（@GisTable / @GisField / @GisGeometry / @GisId / @GisIgnore）
 * 3. 静态 YAML/JSON 全局配置（GlobalMappingConfig）
 * 4. 默认同名匹配（精确匹配 -> 忽略大小写 -> 下划线与驼峰互转）
 */
public class MappingResolver {

    private static final String DEFAULT_MAP_GEOM_KEY = "geometry";

    private final GlobalMappingConfig globalMappingConfig;

    public MappingResolver(GlobalMappingConfig globalMappingConfig) {
        this.globalMappingConfig = globalMappingConfig != null ? globalMappingConfig : GlobalMappingConfig.empty();
    }

    public ResolvedLayerMapping resolve(String layerName,
                                        Class<?> targetType,
                                        MappingConfig runtimeMapping) {
        boolean mapMode = targetType == null || Map.class.isAssignableFrom(targetType);
        LayerMappingConfig runtimeLayer = runtimeMapping != null ? runtimeMapping.resolveForLayer(layerName) : null;
        LayerMappingConfig globalLayer = globalMappingConfig.find(layerName, targetType);

        if (mapMode) {
            return resolveMapMode(layerName, runtimeLayer, globalLayer);
        }
        return resolvePojoMode(layerName, targetType, runtimeLayer, globalLayer);
    }

    private ResolvedLayerMapping resolveMapMode(String layerName,
                                                LayerMappingConfig runtimeLayer,
                                                LayerMappingConfig globalLayer) {
        String effectiveLayer = firstNonBlank(
                runtimeLayer != null ? runtimeLayer.getLayerName() : null,
                layerName,
                globalLayer != null ? globalLayer.getLayerName() : null
        );
        String geomCol = firstNonBlank(
                runtimeLayer != null ? runtimeLayer.getGeometryField() : null,
                globalLayer != null ? globalLayer.getGeometryField() : null,
                DEFAULT_MAP_GEOM_KEY
        );
        Integer defaultSourceSrid = firstNonNull(
                runtimeLayer != null ? runtimeLayer.getDefaultSourceSrid() : null,
                globalLayer != null ? globalLayer.getDefaultSourceSrid() : null
        );
        Integer targetSrid = firstNonNull(
                runtimeLayer != null ? runtimeLayer.getTargetSrid() : null,
                globalLayer != null ? globalLayer.getTargetSrid() : null
        );
        String charset = firstNonBlank(
                runtimeLayer != null ? runtimeLayer.getCharset() : null,
                globalLayer != null ? globalLayer.getCharset() : null
        );

        // 合并静态全局配置与运行时显式映射（运行时覆盖全局）
        Map<String, MutableRule> merged = new LinkedHashMap<>();
        if (globalLayer != null) {
            for (FieldMappingRule rule : globalLayer.getFields()) {
                String key = firstNonBlank(rule.getJavaProperty(), rule.getGisField());
                if (key != null) {
                    merged.computeIfAbsent(key, k -> new MutableRule(k, null, Object.class)).applyRule(rule);
                }
            }
        }
        if (runtimeLayer != null) {
            for (FieldMappingRule rule : runtimeLayer.getFields()) {
                String key = firstNonBlank(rule.getJavaProperty(), rule.getGisField());
                if (key != null) {
                    merged.computeIfAbsent(key, k -> new MutableRule(k, null, Object.class)).applyRule(rule);
                }
            }
        }

        ResolvedFieldMapping geometryField = null;
        List<ResolvedFieldMapping> attributes = new ArrayList<>();
        List<ResolvedFieldMapping> ids = new ArrayList<>();

        for (MutableRule m : merged.values()) {
            ResolvedFieldMapping resolved = m.toResolved();
            if (resolved.ignore()) {
                continue;
            }
            if (resolved.geometry()) {
                geometryField = resolved;
            } else {
                attributes.add(resolved);
                if (resolved.id()) {
                    ids.add(resolved);
                }
            }
        }

        if (geometryField == null) {
            geometryField = new ResolvedFieldMapping(
                    geomCol, null, Geometry.class, geomCol, List.of("geom", "the_geom", "shape", "geometry"),
                    null, null, Map.of(), false, true, GeometryFormat.AUTO, targetSrid,
                    false, null, null, true, Integer.MAX_VALUE
            );
        }

        attributes.sort(Comparator.comparingInt(ResolvedFieldMapping::order));
        return new ResolvedLayerMapping(
                effectiveLayer, Map.class, true, geometryField.gisField(),
                defaultSourceSrid, targetSrid, charset, geometryField, attributes, ids
        );
    }

    private ResolvedLayerMapping resolvePojoMode(String layerName,
                                                 Class<?> pojoClass,
                                                 LayerMappingConfig runtimeLayer,
                                                 LayerMappingConfig globalLayer) {
        GisTable tableAnn = pojoClass.getAnnotation(GisTable.class);

        String effectiveLayer = firstNonBlank(
                runtimeLayer != null ? runtimeLayer.getLayerName() : null,
                layerName,
                tableAnn != null ? tableAnn.layer() : null,
                globalLayer != null ? globalLayer.getLayerName() : null,
                pojoClass.getSimpleName()
        );
        Integer tableSrid = (tableAnn != null && tableAnn.srid() > 0) ? tableAnn.srid() : null;
        Integer defaultSourceSrid = firstNonNull(
                runtimeLayer != null ? runtimeLayer.getDefaultSourceSrid() : null,
                tableSrid,
                globalLayer != null ? globalLayer.getDefaultSourceSrid() : null
        );
        Integer targetSrid = firstNonNull(
                runtimeLayer != null ? runtimeLayer.getTargetSrid() : null,
                tableSrid,
                globalLayer != null ? globalLayer.getTargetSrid() : null
        );
        String charset = firstNonBlank(
                runtimeLayer != null ? runtimeLayer.getCharset() : null,
                tableAnn != null ? tableAnn.charset() : null,
                globalLayer != null ? globalLayer.getCharset() : null
        );

        Map<String, FieldMappingRule> globalByJava = indexByJavaProperty(globalLayer);
        Map<String, FieldMappingRule> runtimeByJava = indexByJavaProperty(runtimeLayer);

        List<Field> fields = collectAllFields(pojoClass);
        ResolvedFieldMapping geometryField = null;
        List<ResolvedFieldMapping> attributes = new ArrayList<>();
        List<ResolvedFieldMapping> ids = new ArrayList<>();

        for (Field field : fields) {
            if (Modifier.isStatic(field.getModifiers()) || Modifier.isTransient(field.getModifiers())) {
                continue;
            }
            field.setAccessible(true);
            String propName = field.getName();

            // 第 4 级：默认同名匹配基线
            MutableRule rule = new MutableRule(propName, field, field.getType());
            if (Geometry.class.isAssignableFrom(field.getType())) {
                rule.geometry = true;
            }

            // 第 3 级：静态 YAML/JSON 全局配置覆盖
            FieldMappingRule globalRule = findMatchingRule(globalByJava, propName);
            if (globalRule != null) {
                rule.applyRule(globalRule);
            }

            // 第 2 级：编译期注解覆盖
            applyAnnotations(field, rule);

            // 第 1 级：运行时显式映射（UI 拖拽 / 导入模板）最高优先级覆盖
            FieldMappingRule runtimeRule = findMatchingRule(runtimeByJava, propName);
            if (runtimeRule != null) {
                rule.applyRule(runtimeRule);
            }

            ResolvedFieldMapping resolved = rule.toResolved();
            if (resolved.ignore()) {
                continue;
            }
            if (resolved.geometry()) {
                geometryField = resolved;
            } else {
                attributes.add(resolved);
                if (resolved.id()) {
                    ids.add(resolved);
                }
            }
        }

        attributes.sort(Comparator.comparingInt(ResolvedFieldMapping::order));
        String geomCol = firstNonBlank(
                runtimeLayer != null ? runtimeLayer.getGeometryField() : null,
                geometryField != null ? geometryField.gisField() : null,
                globalLayer != null ? globalLayer.getGeometryField() : null,
                "geom"
        );
        return new ResolvedLayerMapping(
                effectiveLayer, pojoClass, false, geomCol,
                defaultSourceSrid, targetSrid, charset, geometryField, attributes, ids
        );
    }

    private void applyAnnotations(Field field, MutableRule rule) {
        if (field.isAnnotationPresent(GisIgnore.class)) {
            rule.ignore = true;
            return;
        }
        GisId idAnn = field.getAnnotation(GisId.class);
        if (idAnn != null) {
            rule.id = true;
            if (!idAnn.value().isBlank()) {
                rule.gisField = idAnn.value();
            }
        }
        GisGeometry geomAnn = field.getAnnotation(GisGeometry.class);
        if (geomAnn != null) {
            rule.geometry = true;
            if (!geomAnn.value().isBlank()) {
                rule.gisField = geomAnn.value();
            }
            if (geomAnn.srid() > 0) {
                rule.geometrySrid = geomAnn.srid();
            }
            rule.geometryFormat = geomAnn.format();
        }
        GisField fieldAnn = field.getAnnotation(GisField.class);
        if (fieldAnn != null) {
            if (fieldAnn.ignore()) {
                rule.ignore = true;
            }
            if (!fieldAnn.value().isBlank()) {
                rule.gisField = fieldAnn.value();
            }
            if (fieldAnn.aliases().length > 0) {
                rule.aliases = new ArrayList<>(Arrays.asList(fieldAnn.aliases()));
            }
            if (!fieldAnn.converter().isBlank()) {
                rule.converterName = fieldAnn.converter();
            }
            if (!fieldAnn.format().isBlank()) {
                rule.format = fieldAnn.format();
            }
            if (fieldAnn.dictionary().length > 0) {
                rule.dictionary = parseDictionaryEntries(fieldAnn.dictionary());
            }
            if (fieldAnn.length() > 0) {
                rule.length = fieldAnn.length();
            }
            if (fieldAnn.precision() >= 0) {
                rule.precision = fieldAnn.precision();
            }
            rule.nullable = fieldAnn.nullable();
            if (fieldAnn.order() != Integer.MAX_VALUE) {
                rule.order = fieldAnn.order();
            }
        }
    }

    private Map<String, String> parseDictionaryEntries(String[] entries) {
        Map<String, String> dict = new LinkedHashMap<>();
        for (String entry : entries) {
            if (entry == null || entry.isBlank()) {
                continue;
            }
            int idx = entry.indexOf('=');
            if (idx < 0) {
                idx = entry.indexOf(':');
            }
            if (idx > 0 && idx < entry.length() - 1) {
                dict.put(entry.substring(0, idx).trim(), entry.substring(idx + 1).trim());
            }
        }
        return dict;
    }

    private Map<String, FieldMappingRule> indexByJavaProperty(LayerMappingConfig layerConfig) {
        Map<String, FieldMappingRule> map = new LinkedHashMap<>();
        if (layerConfig == null || layerConfig.getFields() == null) {
            return map;
        }
        for (FieldMappingRule rule : layerConfig.getFields()) {
            String key = firstNonBlank(rule.getJavaProperty(), rule.getGisField());
            if (key != null) {
                map.put(key, rule);
            }
        }
        return map;
    }

    private FieldMappingRule findMatchingRule(Map<String, FieldMappingRule> rules, String propName) {
        if (rules.isEmpty()) {
            return null;
        }
        if (rules.containsKey(propName)) {
            return rules.get(propName);
        }
        return NameMatcher.match(propName, rules.keySet()).map(rules::get).orElse(null);
    }

    private List<Field> collectAllFields(Class<?> clazz) {
        List<Field> result = new ArrayList<>();
        Class<?> current = clazz;
        while (current != null && current != Object.class) {
            result.addAll(Arrays.asList(current.getDeclaredFields()));
            current = current.getSuperclass();
        }
        return result;
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v;
            }
        }
        return null;
    }

    @SafeVarargs
    private static <T> T firstNonNull(T... values) {
        for (T v : values) {
            if (v != null) {
                return v;
            }
        }
        return null;
    }

    private static final class MutableRule {
        final String javaProperty;
        final Field javaField;
        final Class<?> javaType;
        String gisField;
        List<String> aliases = new ArrayList<>();
        String converterName;
        String format;
        Map<String, String> dictionary = new LinkedHashMap<>();
        boolean ignore;
        boolean geometry;
        GeometryFormat geometryFormat = GeometryFormat.AUTO;
        Integer geometrySrid;
        boolean id;
        Integer length;
        Integer precision;
        boolean nullable = true;
        int order = Integer.MAX_VALUE;

        MutableRule(String javaProperty, Field javaField, Class<?> javaType) {
            this.javaProperty = javaProperty;
            this.javaField = javaField;
            this.javaType = javaType;
            this.gisField = javaProperty;
        }

        void applyRule(FieldMappingRule r) {
            if (r.getGisField() != null && !r.getGisField().isBlank()) {
                this.gisField = r.getGisField();
            }
            if (r.getAliases() != null && !r.getAliases().isEmpty()) {
                this.aliases = new ArrayList<>(r.getAliases());
            }
            if (r.getConverter() != null && !r.getConverter().isBlank()) {
                this.converterName = r.getConverter();
            }
            if (r.getFormat() != null && !r.getFormat().isBlank()) {
                this.format = r.getFormat();
            }
            if (r.getDictionary() != null && !r.getDictionary().isEmpty()) {
                this.dictionary = new LinkedHashMap<>(r.getDictionary());
            }
            if (r.getIgnore() != null) {
                this.ignore = r.getIgnore();
            }
            if (r.getGeometry() != null) {
                this.geometry = r.getGeometry();
            }
            if (r.getGeometryFormat() != null) {
                this.geometryFormat = r.getGeometryFormat();
            }
            if (r.getId() != null) {
                this.id = r.getId();
            }
            if (r.getLength() != null) {
                this.length = r.getLength();
            }
            if (r.getPrecision() != null) {
                this.precision = r.getPrecision();
            }
            if (r.getNullable() != null) {
                this.nullable = r.getNullable();
            }
            if (r.getOrder() != null) {
                this.order = r.getOrder();
            }
        }

        ResolvedFieldMapping toResolved() {
            return new ResolvedFieldMapping(
                    javaProperty, javaField, javaType, gisField, aliases,
                    converterName, format, dictionary, ignore, geometry,
                    geometryFormat, geometrySrid, id, length, precision, nullable, order
            );
        }
    }
}
