package com.yonsion.easygis.driver.shapefile;

import com.yonsion.easygis.exception.GisDriverException;
import com.yonsion.easygis.model.ShpFieldNameStrategy;
import org.junit.jupiter.api.Test;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Shapefile DBF 10 字节字段名治理单元测试（UTF-8 / GBK 多字节安全截断、去重与 STRICT 策略）。
 */
class ShpFieldNameTruncatorTest {

    @Test
    void shouldTruncateAndDeduplicateUtf8AndGbkSafely() {
        // UTF-8 下每个中文占 3 字节，10 字节最多容纳 3 个中文字符且不能出现半字乱码
        List<String> names = List.of(
                "land_area_total",
                "land_area_exact",
                "土地利用类型名称",
                "土地利用类型编码"
        );
        Map<String, String> utf8Map = ShpFieldNameTruncator.resolveFieldNames(
                names, StandardCharsets.UTF_8, ShpFieldNameStrategy.AUTO_TRUNCATE_DEDUP);

        assertThat(utf8Map).hasSize(4);
        assertThat(utf8Map.values()).doesNotHaveDuplicates();
        for (String shortName : utf8Map.values()) {
            assertThat(shortName.getBytes(StandardCharsets.UTF_8).length).isLessThanOrEqualTo(10);
        }
        assertThat(utf8Map.get("land_area_total")).isEqualTo("land_area_");
        assertThat(utf8Map.get("land_area_exact")).isEqualTo("land_are_1");
        assertThat(utf8Map.get("土地利用类型名称")).isEqualTo("土地利");
        assertThat(utf8Map.get("土地利用类型编码")).isEqualTo("土地_1");

        // GBK 下每个中文占 2 字节，10 字节可容纳 5 个中文字符
        Charset gbk = Charset.forName("GBK");
        Map<String, String> gbkMap = ShpFieldNameTruncator.resolveFieldNames(
                List.of("土地利用类型名称"), gbk, ShpFieldNameStrategy.AUTO_TRUNCATE_DEDUP);
        assertThat(gbkMap.get("土地利用类型名称")).isEqualTo("土地利用类");
        assertThat(gbkMap.get("土地利用类型名称").getBytes(gbk).length).isLessThanOrEqualTo(10);
    }

    @Test
    void shouldThrowInStrictModeWhenFieldExceedsTenBytes() {
        assertThatThrownBy(() -> ShpFieldNameTruncator.resolveFieldNames(
                List.of("very_long_field_name"), StandardCharsets.UTF_8, ShpFieldNameStrategy.STRICT))
                .isInstanceOf(GisDriverException.class)
                .hasMessageContaining("STRICT");
    }
}
