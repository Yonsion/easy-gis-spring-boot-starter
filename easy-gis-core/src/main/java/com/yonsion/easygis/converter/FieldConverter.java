package com.yonsion.easygis.converter;

/**
 * 双向字段类型转换器 SPI。
 * 宿主将自定义实现声明为 Spring Bean 后会自动装配进 EasyGisEngine，可在注解或模板中按名称调用。
 *
 * @param <S> GIS 侧属性或几何值类型
 * @param <T> Java POJO / Map 侧字段类型
 */
public interface FieldConverter<S, T> {

    String name();

    boolean supports(Class<?> javaType, Class<?> gisType);

    T convertToJava(S gisValue, ConversionContext context);

    S convertToGis(T javaValue, ConversionContext context);
}
