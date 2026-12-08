package com.yonsion.easygis.driver.filegdb;

import com.yonsion.easygis.model.BoundingBox;
import com.yonsion.easygis.model.CrsInfo;
import com.yonsion.easygis.model.GisDatasetMetadata;
import com.yonsion.easygis.model.GisFieldSchema;
import com.yonsion.easygis.model.GisFormat;
import com.yonsion.easygis.model.GisLayerMetadata;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 解析 {@code ogrinfo -ro -al -so} 标准文本输出，兼容 GDAL 3.6.x 及所有更高版本。
 */
public final class OgrInfoOutputParser {

    private static final Pattern EXTENT_PATTERN = Pattern.compile(
            "Extent:\\s*\\(\\s*([-+0-9.eE]+)\\s*,\\s*([-+0-9.eE]+)\\s*\\)\\s*-\\s*\\(\\s*([-+0-9.eE]+)\\s*,\\s*([-+0-9.eE]+)\\s*\\)");
    private static final Pattern FIELD_PATTERN = Pattern.compile(
            "^([A-Za-z0-9_\\u4e00-\\u9fa5.-]+):\\s*([A-Za-z0-9]+)\\s*\\((\\d+)\\.(\\d+)\\)(.*)$");
    private static final Pattern EPSG_ID_PATTERN = Pattern.compile(
            "(?:ID\\[\"EPSG\",(\\d+)\\]|AUTHORITY\\[\"EPSG\",\"(\\d+)\"\\])");

    private OgrInfoOutputParser() {
    }

    public static GisDatasetMetadata parse(String output, String sourceName, GisFormat format) {
        List<GisLayerMetadata> layers = new ArrayList<>();
        String[] lines = output.split("\\r?\\n");

        LayerBuilder current = null;
        boolean inSrsBlock = false;
        StringBuilder srsWkt = new StringBuilder();

        for (String line : lines) {
            if (line.startsWith("Layer name:")) {
                if (current != null) {
                    finalizeSrs(current, srsWkt);
                    layers.add(current.build());
                }
                current = new LayerBuilder(line.substring("Layer name:".length()).trim());
                inSrsBlock = false;
                srsWkt.setLength(0);
                continue;
            }
            if (current == null) {
                continue;
            }

            if (inSrsBlock) {
                // SRS WKT 块结束条件：遇到非缩进且包含 ":" 或 "=" 的后续属性行（如 FID Column / Geometry Column / 字段定义）
                if (!line.startsWith(" ") && !line.startsWith("\t")
                        && (line.startsWith("FID Column")
                        || line.startsWith("Geometry Column")
                        || line.startsWith("Data axis")
                        || FIELD_PATTERN.matcher(line).matches())) {
                    if (line.startsWith("Data axis")) {
                        continue;
                    }
                    finalizeSrs(current, srsWkt);
                    inSrsBlock = false;
                } else {
                    srsWkt.append(line).append('\n');
                    continue;
                }
            }

            if (line.startsWith("Geometry:")) {
                current.geometryType = line.substring("Geometry:".length()).trim();
            } else if (line.startsWith("Feature Count:")) {
                try {
                    current.featureCount = Long.parseLong(line.substring("Feature Count:".length()).trim());
                } catch (NumberFormatException ignored) {
                }
            } else if (line.startsWith("Extent:")) {
                Matcher m = EXTENT_PATTERN.matcher(line);
                if (m.find()) {
                    current.minX = Double.parseDouble(m.group(1));
                    current.minY = Double.parseDouble(m.group(2));
                    current.maxX = Double.parseDouble(m.group(3));
                    current.maxY = Double.parseDouble(m.group(4));
                    current.hasExtent = true;
                }
            } else if (line.startsWith("Layer SRS WKT:")) {
                inSrsBlock = true;
                srsWkt.setLength(0);
                String rest = line.substring("Layer SRS WKT:".length()).trim();
                if (!rest.isEmpty() && !"(unknown)".equalsIgnoreCase(rest)) {
                    srsWkt.append(rest).append('\n');
                }
            } else if (line.startsWith("Geometry Column =")) {
                current.geometryColumn = line.substring("Geometry Column =".length()).trim();
            } else if (!line.startsWith("FID Column") && !line.startsWith("Metadata:")) {
                Matcher fm = FIELD_PATTERN.matcher(line.trim());
                if (fm.matches()) {
                    String fName = fm.group(1);
                    String rawType = fm.group(2);
                    int len = Integer.parseInt(fm.group(3));
                    int prec = Integer.parseInt(fm.group(4));
                    String tail = fm.group(5) != null ? fm.group(5) : "";
                    boolean nullable = !tail.toUpperCase(Locale.ROOT).contains("NOT NULL");
                    Class<?> javaCls = mapOgrTypeToJava(rawType);
                    current.fields.add(new GisFieldSchema(
                            fName,
                            rawType,
                            javaCls.getName(),
                            len > 0 ? len : null,
                            prec > 0 ? prec : null,
                            nullable
                    ));
                }
            }
        }

        if (current != null) {
            finalizeSrs(current, srsWkt);
            layers.add(current.build());
        }
        return new GisDatasetMetadata(format, sourceName, layers);
    }

    private static void finalizeSrs(LayerBuilder builder, StringBuilder srsWkt) {
        String wkt = srsWkt.toString().trim();
        if (wkt.isEmpty() || "(unknown)".equalsIgnoreCase(wkt)) {
            return;
        }
        Integer srid = extractLastEpsgCode(wkt);
        String name = extractCrsName(wkt, srid);
        builder.crs = new CrsInfo(srid, srid != null ? "EPSG" : null, name, wkt);
    }

    private static Integer extractLastEpsgCode(String wkt) {
        Matcher m = EPSG_ID_PATTERN.matcher(wkt);
        Integer last = null;
        while (m.find()) {
            String code = m.group(1) != null ? m.group(1) : m.group(2);
            if (code != null) {
                last = Integer.parseInt(code);
            }
        }
        return last;
    }

    private static String extractCrsName(String wkt, Integer srid) {
        int q1 = wkt.indexOf('"');
        if (q1 >= 0) {
            int q2 = wkt.indexOf('"', q1 + 1);
            if (q2 > q1) {
                return wkt.substring(q1 + 1, q2);
            }
        }
        return srid != null ? "EPSG:" + srid : null;
    }

    private static Class<?> mapOgrTypeToJava(String ogrType) {
        return switch (ogrType.toLowerCase(Locale.ROOT)) {
            case "integer" -> Integer.class;
            case "integer64" -> Long.class;
            case "real" -> Double.class;
            case "date" -> LocalDate.class;
            case "datetime" -> LocalDateTime.class;
            case "binary" -> byte[].class;
            default -> String.class;
        };
    }

    private static final class LayerBuilder {
        final String layerName;
        String geometryColumn = "SHAPE";
        String geometryType = "Geometry";
        long featureCount = 0L;
        boolean hasExtent = false;
        double minX, minY, maxX, maxY;
        CrsInfo crs = CrsInfo.unknown();
        final List<GisFieldSchema> fields = new ArrayList<>();

        LayerBuilder(String layerName) {
            this.layerName = layerName;
        }

        GisLayerMetadata build() {
            BoundingBox extent = hasExtent
                    ? new BoundingBox(minX, minY, maxX, maxY, crs.srid())
                    : null;
            return new GisLayerMetadata(layerName, geometryColumn, geometryType, featureCount, extent, crs, fields);
        }
    }
}
