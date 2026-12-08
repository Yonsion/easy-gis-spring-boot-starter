package com.yonsion.easygis.driver.shapefile;

import com.yonsion.easygis.exception.GisDriverException;
import com.yonsion.easygis.model.ShpFieldNameStrategy;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Shapefile DBF 字段名 10 字节治理工具：
 * DBF 规范严格限制字段名最大 10 字节（UTF-8 中文 3 字节，GBK 中文 2 字节）。
 * <ul>
 *     <li>{@link ShpFieldNameStrategy#AUTO_TRUNCATE_DEDUP}：按目标字符集安全截断（不劈裂多字节字符）并自动追加数字后缀去重，同时返回完整对照表。</li>
 *     <li>{@link ShpFieldNameStrategy#STRICT}：任何字段名超过 10 字节直接抛出异常。</li>
 * </ul>
 */
public final class ShpFieldNameTruncator {

    public static final int MAX_DBF_FIELD_BYTES = 10;

    private ShpFieldNameTruncator() {
    }

    /**
     * 对一组原始字段名执行 DBF 10 字节治理，返回「原始字段名 -> 实际 DBF 字段名」映射表。
     */
    public static Map<String, String> resolveFieldNames(List<String> originalNames,
                                                        Charset charset,
                                                        ShpFieldNameStrategy strategy) {
        Charset effectiveCharset = charset != null ? charset : StandardCharsets.UTF_8;
        ShpFieldNameStrategy effectiveStrategy = strategy != null ? strategy : ShpFieldNameStrategy.AUTO_TRUNCATE_DEDUP;

        Map<String, String> mapping = new LinkedHashMap<>();
        Set<String> usedLowerCase = new LinkedHashSet<>();

        for (String original : originalNames) {
            String candidate = original == null ? "" : original.trim();
            if (candidate.isEmpty()) {
                candidate = "field";
            }
            int byteLen = candidate.getBytes(effectiveCharset).length;
            if (byteLen > MAX_DBF_FIELD_BYTES && effectiveStrategy == ShpFieldNameStrategy.STRICT) {
                throw new GisDriverException(
                        String.format("Shapefile 字段名 '%s' 在字符集 %s 下占 %d 字节，超过 DBF 最大 10 字节限制（STRICT 模式）",
                                candidate, effectiveCharset.name(), byteLen));
            }

            String truncated = truncateToMaxBytes(candidate, effectiveCharset, MAX_DBF_FIELD_BYTES);
            String unique = ensureUnique(truncated, effectiveCharset, usedLowerCase);
            usedLowerCase.add(unique.toLowerCase(Locale.ROOT));
            mapping.put(original, unique);
        }
        return mapping;
    }

    /**
     * 按字符集精确截断到不超过 {@code maxBytes} 字节，绝不截断半个多字节字符。
     */
    public static String truncateToMaxBytes(String text, Charset charset, int maxBytes) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        if (text.getBytes(charset).length <= maxBytes) {
            return text;
        }
        StringBuilder sb = new StringBuilder();
        int currentBytes = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            String ch = new String(Character.toChars(cp));
            int chBytes = ch.getBytes(charset).length;
            if (currentBytes + chBytes > maxBytes) {
                break;
            }
            sb.append(ch);
            currentBytes += chBytes;
            i += Character.charCount(cp);
        }
        return sb.toString();
    }

    private static String ensureUnique(String base, Charset charset, Set<String> usedLowerCase) {
        if (!usedLowerCase.contains(base.toLowerCase(Locale.ROOT))) {
            return base;
        }
        for (int seq = 1; seq < 10_000; seq++) {
            String suffix = "_" + seq;
            int suffixBytes = suffix.getBytes(charset).length;
            int prefixMax = Math.max(1, MAX_DBF_FIELD_BYTES - suffixBytes);
            String prefix = truncateToMaxBytes(base, charset, prefixMax);
            String candidate = prefix + suffix;
            if (candidate.getBytes(charset).length <= MAX_DBF_FIELD_BYTES
                    && !usedLowerCase.contains(candidate.toLowerCase(Locale.ROOT))) {
                return candidate;
            }
        }
        throw new GisDriverException("无法为字段名 '" + base + "' 生成唯一的 DBF 10 字节短名称");
    }
}
