package com.yonsion.easygis.converter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 内置与自定义 {@link FieldConverter} SPI 注册表。
 */
public class FieldConverterRegistry {

    private final Map<String, FieldConverter<?, ?>> byName = new LinkedHashMap<>();
    private final List<FieldConverter<?, ?>> ordered = new ArrayList<>();

    public FieldConverterRegistry() {
        registerDefaults();
    }

    public FieldConverterRegistry(List<FieldConverter<?, ?>> customConverters) {
        registerDefaults();
        if (customConverters != null) {
            for (FieldConverter<?, ?> converter : customConverters) {
                register(converter);
            }
        }
    }

    private void registerDefaults() {
        register(new GeometryFieldConverter());
        register(new DateTimeFieldConverter());
        register(new NumberFieldConverter());
        register(new BooleanFieldConverter());
        register(new EnumFieldConverter());
        register(new InlineDictionaryFieldConverter());
        register(new StringCharsetFieldConverter());
    }

    public final void register(FieldConverter<?, ?> converter) {
        if (converter == null) {
            return;
        }
        if (converter.name() != null && !converter.name().isBlank()) {
            byName.put(converter.name(), converter);
        }
        // 后注册的自定义转换器在按类型查找时优先级更高
        ordered.removeIf(existing -> existing.name() != null && existing.name().equals(converter.name()));
        ordered.add(0, converter);
    }

    public Optional<FieldConverter<?, ?>> findByName(String name) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(byName.get(name));
    }

    public Optional<FieldConverter<?, ?>> findForTypes(Class<?> javaType, Class<?> gisType) {
        for (FieldConverter<?, ?> converter : ordered) {
            // 仅当字段显式配置字典映射时才调用内联字典转换器
            if (InlineDictionaryFieldConverter.NAME.equals(converter.name())) {
                continue;
            }
            if (converter.supports(javaType, gisType)) {
                return Optional.of(converter);
            }
        }
        return Optional.empty();
    }
}
