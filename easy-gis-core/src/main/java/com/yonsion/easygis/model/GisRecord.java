package com.yonsion.easygis.model;

import org.locationtech.jts.geom.Geometry;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 在读写流水线中流转的驱动无关 GIS 要素记录。
 */
public final class GisRecord {

    private final String layerName;
    private final String fid;
    private final long rowNumber;
    private Geometry geometry;
    private final Map<String, Object> attributes;
    private CrsInfo sourceCrs;

    public GisRecord(String layerName,
                     String fid,
                     long rowNumber,
                     Geometry geometry,
                     Map<String, Object> attributes,
                     CrsInfo sourceCrs) {
        this.layerName = layerName;
        this.fid = fid;
        this.rowNumber = rowNumber;
        this.geometry = geometry;
        this.attributes = attributes != null ? new LinkedHashMap<>(attributes) : new LinkedHashMap<>();
        this.sourceCrs = sourceCrs != null ? sourceCrs : CrsInfo.unknown();
    }

    public String getLayerName() {
        return layerName;
    }

    public String getFid() {
        return fid;
    }

    public long getRowNumber() {
        return rowNumber;
    }

    public Geometry getGeometry() {
        return geometry;
    }

    public void setGeometry(Geometry geometry) {
        this.geometry = geometry;
    }

    public Map<String, Object> getAttributes() {
        return attributes;
    }

    public Map<String, Object> getReadOnlyAttributes() {
        return Collections.unmodifiableMap(attributes);
    }

    public CrsInfo getSourceCrs() {
        return sourceCrs;
    }

    public void setSourceCrs(CrsInfo sourceCrs) {
        this.sourceCrs = sourceCrs != null ? sourceCrs : CrsInfo.unknown();
    }
}
