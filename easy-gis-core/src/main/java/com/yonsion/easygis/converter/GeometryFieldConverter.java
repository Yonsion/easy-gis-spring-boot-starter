package com.yonsion.easygis.converter;

import com.yonsion.easygis.model.GeometryFormat;
import org.locationtech.jts.geom.Geometry;

/**
 * 双向几何字段转换器，自动桥接 JTS Geometry、WKT、GeoJSON 与 WKB。
 */
public class GeometryFieldConverter implements FieldConverter<Object, Object> {

    public static final String NAME = "geometry";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public boolean supports(Class<?> javaType, Class<?> gisType) {
        return (javaType != null && Geometry.class.isAssignableFrom(javaType))
                || (gisType != null && Geometry.class.isAssignableFrom(gisType));
    }

    @Override
    public Object convertToJava(Object gisValue, ConversionContext context) {
        if (gisValue == null) {
            return null;
        }
        Geometry jts = GeometryCodec.toJts(gisValue, GeometryFormat.AUTO);
        return GeometryCodec.fromJts(jts, context.getJavaType(), context.getGeometryFormat());
    }

    @Override
    public Object convertToGis(Object javaValue, ConversionContext context) {
        if (javaValue == null) {
            return null;
        }
        GeometryFormat hint = context != null ? context.getGeometryFormat() : GeometryFormat.AUTO;
        Geometry jts = GeometryCodec.toJts(javaValue, hint);
        if (jts != null && context != null && context.getSrid() != null && context.getSrid() > 0 && jts.getSRID() <= 0) {
            jts.setSRID(context.getSrid());
        }
        return jts;
    }
}
