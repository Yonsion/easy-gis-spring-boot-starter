package com.yonsion.easygis.converter;

import com.yonsion.easygis.exception.GisConversionException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Date;
import java.util.List;

/**
 * 双向日期时间转换器，支持 LocalDate、LocalDateTime、Instant、OffsetDateTime 与 java.util.Date 多格式解析与格式化输出。
 */
public class DateTimeFieldConverter implements FieldConverter<Object, Object> {

    public static final String NAME = "dateTime";

    private static final List<DateTimeFormatter> DATE_TIME_FORMATTERS = List.of(
            DateTimeFormatter.ISO_LOCAL_DATE_TIME,
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
            DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss"),
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
    );

    private static final List<DateTimeFormatter> DATE_FORMATTERS = List.of(
            DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("yyyy/MM/dd"),
            DateTimeFormatter.ofPattern("yyyyMMdd")
    );

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public boolean supports(Class<?> javaType, Class<?> gisType) {
        return javaType == LocalDate.class
                || javaType == LocalDateTime.class
                || javaType == Instant.class
                || javaType == OffsetDateTime.class
                || javaType == Date.class;
    }

    @Override
    public Object convertToJava(Object gisValue, ConversionContext context) {
        if (gisValue == null) {
            return null;
        }
        Class<?> target = context.getJavaType();
        if (target != null && target.isInstance(gisValue)) {
            return gisValue;
        }
        String format = context.getFormat();
        ZoneId zone = ZoneId.systemDefault();

        if (gisValue instanceof Date date) {
            Instant instant = date.toInstant();
            if (target == LocalDate.class) {
                return instant.atZone(zone).toLocalDate();
            }
            if (target == LocalDateTime.class) {
                return instant.atZone(zone).toLocalDateTime();
            }
            if (target == Instant.class) {
                return instant;
            }
            if (target == OffsetDateTime.class) {
                return instant.atZone(zone).toOffsetDateTime();
            }
            return date;
        }

        String text = String.valueOf(gisValue).trim();
        if (text.isEmpty()) {
            return null;
        }

        if (target == LocalDate.class) {
            return parseLocalDate(text, format, context.getGisFieldName());
        }
        if (target == LocalDateTime.class) {
            return parseLocalDateTime(text, format, context.getGisFieldName());
        }
        if (target == Instant.class) {
            try {
                return Instant.parse(text);
            } catch (DateTimeParseException ignored) {
                return parseLocalDateTime(text, format, context.getGisFieldName()).atZone(zone).toInstant();
            }
        }
        if (target == OffsetDateTime.class) {
            try {
                return OffsetDateTime.parse(text);
            } catch (DateTimeParseException ignored) {
                return parseLocalDateTime(text, format, context.getGisFieldName()).atZone(zone).toOffsetDateTime();
            }
        }
        if (target == Date.class) {
            return Date.from(parseLocalDateTime(text, format, context.getGisFieldName()).atZone(zone).toInstant());
        }
        throw new GisConversionException(context.getGisFieldName(), gisValue,
                "Unsupported date target type: " + target);
    }

    @Override
    public Object convertToGis(Object javaValue, ConversionContext context) {
        if (javaValue == null) {
            return null;
        }
        String format = context != null ? context.getFormat() : null;
        ZoneId zone = ZoneId.systemDefault();

        if (format != null && !format.isBlank()) {
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern(format);
            if (javaValue instanceof LocalDate ld) {
                return ld.format(fmt);
            }
            if (javaValue instanceof LocalDateTime ldt) {
                return ldt.format(fmt);
            }
            if (javaValue instanceof OffsetDateTime odt) {
                return odt.format(fmt);
            }
            if (javaValue instanceof Instant inst) {
                return fmt.format(inst.atZone(zone));
            }
            if (javaValue instanceof Date d) {
                return fmt.format(d.toInstant().atZone(zone));
            }
        }

        if (javaValue instanceof LocalDate ld) {
            return ld.format(DateTimeFormatter.ISO_LOCAL_DATE);
        }
        if (javaValue instanceof LocalDateTime ldt) {
            return ldt.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        }
        if (javaValue instanceof OffsetDateTime odt) {
            return odt.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        }
        if (javaValue instanceof Instant inst) {
            return inst.toString();
        }
        if (javaValue instanceof Date d) {
            return d;
        }
        return String.valueOf(javaValue);
    }

    private LocalDate parseLocalDate(String text, String format, String fieldName) {
        if (format != null && !format.isBlank()) {
            try {
                return LocalDate.parse(text, DateTimeFormatter.ofPattern(format));
            } catch (DateTimeParseException e) {
                throw new GisConversionException(fieldName, text,
                        "Failed to parse LocalDate with format '" + format + "'", e);
            }
        }
        for (DateTimeFormatter fmt : DATE_FORMATTERS) {
            try {
                return LocalDate.parse(text, fmt);
            } catch (DateTimeParseException ignored) {
            }
        }
        try {
            return parseLocalDateTime(text, null, fieldName).toLocalDate();
        } catch (GisConversionException e) {
            throw new GisConversionException(fieldName, text, "Unable to parse LocalDate: " + text, e);
        }
    }

    private LocalDateTime parseLocalDateTime(String text, String format, String fieldName) {
        if (format != null && !format.isBlank()) {
            try {
                return LocalDateTime.parse(text, DateTimeFormatter.ofPattern(format));
            } catch (DateTimeParseException e) {
                try {
                    return LocalDate.parse(text, DateTimeFormatter.ofPattern(format)).atStartOfDay();
                } catch (DateTimeParseException ignored) {
                    throw new GisConversionException(fieldName, text,
                            "Failed to parse LocalDateTime with format '" + format + "'", e);
                }
            }
        }
        for (DateTimeFormatter fmt : DATE_TIME_FORMATTERS) {
            try {
                return LocalDateTime.parse(text, fmt);
            } catch (DateTimeParseException ignored) {
            }
        }
        for (DateTimeFormatter fmt : DATE_FORMATTERS) {
            try {
                return LocalDate.parse(text, fmt).atStartOfDay();
            } catch (DateTimeParseException ignored) {
            }
        }
        throw new GisConversionException(fieldName, text, "Unable to parse LocalDateTime: " + text);
    }
}
