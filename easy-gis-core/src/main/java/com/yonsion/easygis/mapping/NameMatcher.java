package com.yonsion.easygis.mapping;

import java.util.Collection;
import java.util.Locale;
import java.util.Optional;

/**
 * 第 4 级默认同名匹配器：
 * 1. 精确匹配
 * 2. 忽略大小写匹配
 * 3. 下划线（snake_case）与驼峰（camelCase）互转匹配
 */
public final class NameMatcher {

    private NameMatcher() {
    }

    public static Optional<String> match(String targetName, Collection<String> candidates) {
        if (targetName == null || targetName.isBlank() || candidates == null || candidates.isEmpty()) {
            return Optional.empty();
        }
        for (String c : candidates) {
            if (targetName.equals(c)) {
                return Optional.of(c);
            }
        }
        for (String c : candidates) {
            if (targetName.equalsIgnoreCase(c)) {
                return Optional.of(c);
            }
        }
        String normTarget = normalize(targetName);
        for (String c : candidates) {
            if (normTarget.equals(normalize(c))) {
                return Optional.of(c);
            }
        }
        return Optional.empty();
    }

    public static String toSnakeCase(String camel) {
        if (camel == null || camel.isEmpty()) {
            return camel;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < camel.length(); i++) {
            char ch = camel.charAt(i);
            if (Character.isUpperCase(ch)) {
                if (i > 0 && camel.charAt(i - 1) != '_' && !Character.isUpperCase(camel.charAt(i - 1))) {
                    sb.append('_');
                }
                sb.append(Character.toLowerCase(ch));
            } else {
                sb.append(ch);
            }
        }
        return sb.toString();
    }

    public static String normalize(String name) {
        if (name == null) {
            return "";
        }
        return name.replace("_", "").replace("-", "").toLowerCase(Locale.ROOT);
    }
}
