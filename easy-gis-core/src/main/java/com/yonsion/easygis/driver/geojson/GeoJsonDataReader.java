package com.yonsion.easygis.driver.geojson;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yonsion.easygis.converter.GeometryCodec;
import com.yonsion.easygis.driver.CloseableIterator;
import com.yonsion.easygis.driver.DriverOptions;
import com.yonsion.easygis.driver.DriverReadRequest;
import com.yonsion.easygis.driver.GisDataReader;
import com.yonsion.easygis.exception.GisDriverException;
import com.yonsion.easygis.model.BoundingBox;
import com.yonsion.easygis.model.CrsInfo;
import com.yonsion.easygis.model.GisDatasetMetadata;
import com.yonsion.easygis.model.GisFieldSchema;
import com.yonsion.easygis.model.GisFormat;
import com.yonsion.easygis.model.GisLayerMetadata;
import com.yonsion.easygis.model.GisRecord;
import org.locationtech.jts.geom.Envelope;
import org.locationtech.jts.geom.Geometry;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 纯 Java 流式 GeoJSON / GeoJSONSeq 读取驱动（基于 Jackson Streaming + JTS），
 * 支持大文件低内存逐要素迭代与多文件目录预览。
 */
public class GeoJsonDataReader implements GisDataReader {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern EPSG_PATTERN = Pattern.compile("EPSG[:/]+(\\d+)", Pattern.CASE_INSENSITIVE);

    @Override
    public boolean supports(GisFormat format) {
        return format == GisFormat.GEO_JSON;
    }

    @Override
    public GisDatasetMetadata readMetadata(Path resolvedPath, DriverOptions options) {
        List<Path> files = discoverGeoJsonFiles(resolvedPath);
        if (files.isEmpty()) {
            throw new GisDriverException("未找到任何 GeoJSON 文件: " + resolvedPath);
        }
        List<GisLayerMetadata> layers = new ArrayList<>();
        for (Path file : files) {
            layers.add(inspectSingleFile(file, options));
        }
        return new GisDatasetMetadata(GisFormat.GEO_JSON, resolvedPath.getFileName().toString(), layers);
    }

    @Override
    public CloseableIterator<GisRecord> openLayer(Path resolvedPath, DriverReadRequest request) {
        List<Path> files = discoverGeoJsonFiles(resolvedPath);
        if (files.isEmpty()) {
            throw new GisDriverException("未找到任何 GeoJSON 文件: " + resolvedPath);
        }
        Path target = selectFile(files, request.layerName());
        String layerName = stripExtension(target.getFileName().toString());
        if (isGeoJsonSeq(target)) {
            return openGeoJsonSeq(target, layerName, CrsInfo.ofSrid(4326));
        }
        return openFeatureCollection(target, layerName);
    }

    private GisLayerMetadata inspectSingleFile(Path file, DriverOptions options) {
        String layerName = stripExtension(file.getFileName().toString());
        long count = 0L;
        Envelope env = new Envelope();
        String geomType = "Geometry";
        CrsInfo crs = CrsInfo.ofSrid(4326);
        Map<String, Class<?>> fieldTypes = new LinkedHashMap<>();

        try (CloseableIterator<GisRecord> it = openLayer(file, new DriverReadRequest(layerName, null, null, options))) {
            while (it.hasNext()) {
                GisRecord rec = it.next();
                count++;
                if (rec.getSourceCrs() != null && rec.getSourceCrs().isDefined()) {
                    crs = rec.getSourceCrs();
                }
                if (rec.getGeometry() != null && !rec.getGeometry().isEmpty()) {
                    if ("Geometry".equals(geomType)) {
                        geomType = rec.getGeometry().getGeometryType();
                    }
                    env.expandToInclude(rec.getGeometry().getEnvelopeInternal());
                }
                for (Map.Entry<String, Object> e : rec.getAttributes().entrySet()) {
                    if (!fieldTypes.containsKey(e.getKey()) || fieldTypes.get(e.getKey()) == Object.class) {
                        fieldTypes.put(e.getKey(), e.getValue() != null ? e.getValue().getClass() : Object.class);
                    }
                }
            }
        }
        BoundingBox bbox = env.isNull() ? null
                : new BoundingBox(env.getMinX(), env.getMinY(), env.getMaxX(), env.getMaxY(), crs.srid());
        List<GisFieldSchema> fields = new ArrayList<>();
        for (Map.Entry<String, Class<?>> e : fieldTypes.entrySet()) {
            Class<?> cls = e.getValue() == Object.class ? String.class : e.getValue();
            fields.add(GisFieldSchema.of(e.getKey(), cls.getSimpleName(), cls));
        }
        return new GisLayerMetadata(layerName, "geometry", geomType, count, bbox, crs, fields);
    }

    private CloseableIterator<GisRecord> openFeatureCollection(Path file, String layerName) {
        InputStream in = null;
        JsonParser parser = null;
        boolean handedOff = false;
        try {
            in = Files.newInputStream(file);
            parser = MAPPER.getFactory().createParser(in);
            CrsInfo detectedCrs = CrsInfo.ofSrid(4326);

            JsonToken root = parser.nextToken();
            if (root != JsonToken.START_OBJECT) {
                throw new GisDriverException("无效的 GeoJSON 根节点（期望 JSON Object）: " + file);
            }

            // 查找 features 数组或单 Feature 结构
            boolean foundFeaturesArray = false;
            JsonNode singleFeature = null;
            JsonToken fieldToken;
            while ((fieldToken = parser.nextToken()) != null && fieldToken != JsonToken.END_OBJECT) {
                String fieldName = parser.currentName();
                JsonToken valToken = parser.nextToken();
                if ("crs".equals(fieldName)) {
                    JsonNode crsNode = MAPPER.readTree(parser);
                    CrsInfo parsed = parseGeoJsonCrs(crsNode);
                    if (parsed.isDefined()) {
                        detectedCrs = parsed;
                    }
                } else if ("features".equals(fieldName) && valToken == JsonToken.START_ARRAY) {
                    foundFeaturesArray = true;
                    break;
                } else if ("type".equals(fieldName) && "Feature".equals(parser.getValueAsString())) {
                    // 回退读整棵树以处理单 Feature GeoJSON（先释放流再整树读取）
                    closeQuietly(parser, in);
                    parser = null;
                    in = null;
                    singleFeature = MAPPER.readTree(file.toFile());
                    break;
                } else {
                    parser.skipChildren();
                }
            }

            CrsInfo finalCrs = detectedCrs;
            if (singleFeature != null) {
                GisRecord one = featureNodeToRecord(singleFeature, layerName, 1L, finalCrs);
                Iterator<GisRecord> single = List.of(one).iterator();
                return new CloseableIterator<>() {
                    @Override
                    public boolean hasNext() {
                        return single.hasNext();
                    }

                    @Override
                    public GisRecord next() {
                        return single.next();
                    }

                    @Override
                    public void close() {
                    }
                };
            }

            if (!foundFeaturesArray) {
                return emptyIterator();
            }

            JsonParser finalParser = parser;
            InputStream finalIn = in;
            handedOff = true;
            return new CloseableIterator<>() {
                private GisRecord nextRecord;
                private long rowNumber = 0L;
                private boolean closed = false;

                @Override
                public boolean hasNext() {
                    if (nextRecord != null) {
                        return true;
                    }
                    if (closed) {
                        return false;
                    }
                    try {
                        JsonToken token = finalParser.nextToken();
                        if (token == null || token == JsonToken.END_ARRAY) {
                            close();
                            return false;
                        }
                        JsonNode featureNode = MAPPER.readTree(finalParser);
                        rowNumber++;
                        nextRecord = featureNodeToRecord(featureNode, layerName, rowNumber, finalCrs);
                        return true;
                    } catch (IOException e) {
                        close();
                        throw new GisDriverException("流式解析 GeoJSON 要素失败: " + e.getMessage(), e);
                    } catch (Throwable t) {
                        close();
                        throw t;
                    }
                }

                @Override
                public GisRecord next() {
                    if (!hasNext()) {
                        throw new NoSuchElementException();
                    }
                    GisRecord rec = nextRecord;
                    nextRecord = null;
                    return rec;
                }

                @Override
                public void close() {
                    if (!closed) {
                        closed = true;
                        closeQuietly(finalParser, finalIn);
                    }
                }
            };
        } catch (IOException e) {
            throw new GisDriverException("打开 GeoJSON 文件失败: " + file + " -> " + e.getMessage(), e);
        } finally {
            if (!handedOff) {
                closeQuietly(parser, in);
            }
        }
    }

    /**
     * 读取换行分隔的 GeoJSONSeq（含可选 RFC 8142 0x1E 记录分隔符）。
     */
    public static CloseableIterator<GisRecord> openGeoJsonSeq(Path file, String layerName, CrsInfo crs) {
        try {
            BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8);
            return openGeoJsonSeqReader(reader, layerName, crs, null);
        } catch (IOException e) {
            throw new GisDriverException("打开 GeoJSONSeq 文件失败: " + file, e);
        }
    }

    /**
     * 供 GDAL CLI（ogr2ogr -f GeoJSONSeq /vsistdout/）复用的通用 GeoJSONSeq 流式解析器。
     */
    public static CloseableIterator<GisRecord> openGeoJsonSeqReader(BufferedReader reader,
                                                                    String layerName,
                                                                    CrsInfo crs,
                                                                    Runnable onClose) {
        CrsInfo effectiveCrs = crs != null ? crs : CrsInfo.ofSrid(4326);
        return new CloseableIterator<>() {
            private GisRecord nextRecord;
            private long rowNumber = 0L;
            private boolean closed = false;

            @Override
            public boolean hasNext() {
                if (nextRecord != null) {
                    return true;
                }
                if (closed) {
                    return false;
                }
                try {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        String trimmed = line.replace("\u001E", "").trim();
                        if (trimmed.isEmpty()) {
                            continue;
                        }
                        JsonNode node = MAPPER.readTree(trimmed);
                        rowNumber++;
                        nextRecord = featureNodeToRecord(node, layerName, rowNumber, effectiveCrs);
                        return true;
                    }
                    close();
                    return false;
                } catch (IOException e) {
                    close();
                    throw new GisDriverException("流式读取 GeoJSONSeq 失败: " + e.getMessage(), e);
                } catch (Throwable t) {
                    close();
                    throw t;
                }
            }

            @Override
            public GisRecord next() {
                if (!hasNext()) {
                    throw new NoSuchElementException();
                }
                GisRecord rec = nextRecord;
                nextRecord = null;
                return rec;
            }

            @Override
            public void close() {
                if (!closed) {
                    closed = true;
                    try {
                        reader.close();
                    } catch (IOException ignored) {
                    } finally {
                        if (onClose != null) {
                            onClose.run();
                        }
                    }
                }
            }
        };
    }

    public static GisRecord featureNodeToRecord(JsonNode featureNode, String layerName, long rowNumber, CrsInfo crs) {
        String fid = featureNode.hasNonNull("id") ? featureNode.get("id").asText() : String.valueOf(rowNumber);
        Geometry geom = GeometryCodec.fromGeoJsonNode(featureNode.get("geometry"));
        if (geom != null && crs != null && crs.srid() != null && crs.srid() > 0 && geom.getSRID() <= 0) {
            geom.setSRID(crs.srid());
        }
        Map<String, Object> attrs = new LinkedHashMap<>();
        JsonNode props = featureNode.get("properties");
        if (props != null && props.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> fields = props.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                attrs.put(entry.getKey(), unwrapJsonNode(entry.getValue()));
            }
        }
        return new GisRecord(layerName, fid, rowNumber, geom, attrs, crs);
    }

    private static Object unwrapJsonNode(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isTextual()) {
            return node.asText();
        }
        if (node.isInt()) {
            return node.intValue();
        }
        if (node.isLong()) {
            return node.longValue();
        }
        if (node.isFloatingPointNumber()) {
            return node.doubleValue();
        }
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        return node.toString();
    }

    private static CrsInfo parseGeoJsonCrs(JsonNode crsNode) {
        if (crsNode == null || crsNode.isNull()) {
            return CrsInfo.unknown();
        }
        String name = crsNode.path("properties").path("name").asText("");
        if (name.isBlank()) {
            return CrsInfo.unknown();
        }
        Matcher m = EPSG_PATTERN.matcher(name);
        if (m.find()) {
            int srid = Integer.parseInt(m.group(1));
            return new CrsInfo(srid, "EPSG", name, null);
        }
        return new CrsInfo(null, null, name, null);
    }

    private boolean isGeoJsonSeq(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".geojsonl") || name.endsWith(".ndjson")) {
            return true;
        }
        try (BufferedReader br = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String first = br.readLine();
            if (first != null) {
                String trimmed = first.replace("\u001E", "").trim();
                return first.startsWith("\u001E") || (trimmed.startsWith("{") && trimmed.contains("\"type\":\"Feature\"") && !trimmed.contains("FeatureCollection"));
            }
        } catch (IOException ignored) {
        }
        return false;
    }

    private List<Path> discoverGeoJsonFiles(Path resolvedPath) {
        if (Files.isRegularFile(resolvedPath)) {
            return List.of(resolvedPath);
        }
        try (Stream<Path> walk = Files.walk(resolvedPath, 4)) {
            return walk.filter(Files::isRegularFile)
                    .filter(p -> {
                        String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
                        return n.endsWith(".geojson") || n.endsWith(".json") || n.endsWith(".geojsonl");
                    })
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .toList();
        } catch (IOException e) {
            throw new GisDriverException("扫描 GeoJSON 目录失败: " + resolvedPath, e);
        }
    }

    private Path selectFile(List<Path> files, String layerName) {
        if (layerName == null || layerName.isBlank()) {
            return files.get(0);
        }
        for (Path f : files) {
            if (stripExtension(f.getFileName().toString()).equalsIgnoreCase(layerName)) {
                return f;
            }
        }
        throw new GisDriverException("未在 GeoJSON 数据集中找到指定图层: " + layerName);
    }

    private static String stripExtension(String fileName) {
        int idx = fileName.lastIndexOf('.');
        return idx > 0 ? fileName.substring(0, idx) : fileName;
    }

    private static void closeQuietly(JsonParser parser, InputStream in) {
        try {
            if (parser != null) {
                parser.close();
            }
        } catch (IOException ignored) {
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static CloseableIterator<GisRecord> emptyIterator() {
        return new CloseableIterator<>() {
            @Override
            public boolean hasNext() {
                return false;
            }

            @Override
            public GisRecord next() {
                throw new NoSuchElementException();
            }

            @Override
            public void close() {
            }
        };
    }
}
