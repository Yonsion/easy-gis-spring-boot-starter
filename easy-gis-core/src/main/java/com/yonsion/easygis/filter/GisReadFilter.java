package com.yonsion.easygis.filter;

/**
 * 统一读取过滤条件，组合标准 ECQL 属性过滤与 BBox 空间过滤。
 */
public record GisReadFilter(
        String cqlFilter,
        BBoxFilter bboxFilter
) {
    public static GisReadFilter empty() {
        return new GisReadFilter(null, null);
    }

    public boolean hasCql() {
        return cqlFilter != null && !cqlFilter.isBlank();
    }

    public boolean hasBBox() {
        return bboxFilter != null;
    }

    public boolean isEmpty() {
        return !hasCql() && !hasBBox();
    }
}
