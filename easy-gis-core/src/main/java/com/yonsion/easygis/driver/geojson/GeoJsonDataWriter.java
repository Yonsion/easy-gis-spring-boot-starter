package com.yonsion.easygis.driver.geojson;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yonsion.easygis.converter.GeometryCodec;
import com.yonsion.easygis.driver.GisDataWriter;
import com.yonsion.easygis.driver.GisWriteSession;
import com.yonsion.easygis.driver.LayerWriteSchema;
import com.yonsion.easygis.driver.WriteSessionOptions;
import com.yonsion.easygis.exception.GisDriverException;
import com.yonsion.easygis.io.GisOutputTarget;
import com.yonsion.easygis.io.ZipUtils;
import com.yonsion.easygis.model.GisFormat;
import com.yonsion.easygis.model.GisRecord;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * 纯 Java 流式 GeoJSON 写出驱动（基于 Jackson JsonGenerator + JTS），
 * 支持单图层直出与多图层打包 .zip / 目录输出。
 */
public class GeoJsonDataWriter implements GisDataWriter {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    public boolean supports(GisFormat format) {
        return format == GisFormat.GEO_JSON;
    }

    @Override
    public GisWriteSession openSession(Path workDir, WriteSessionOptions options) {
        return new GeoJsonWriteSession(workDir);
    }

    private static final class GeoJsonWriteSession implements GisWriteSession {

        private final Path stageDir;
        private final List<Path> writtenFiles = new ArrayList<>();

        GeoJsonWriteSession(Path workDir) {
            this.stageDir = workDir.resolve("geojson-stage");
            try {
                Files.createDirectories(stageDir);
            } catch (IOException e) {
                throw new GisDriverException("创建 GeoJSON 暂存目录失败: " + stageDir, e);
            }
        }

        @Override
        public long writeLayer(LayerWriteSchema schema, Iterator<GisRecord> records) {
            String layerName = (schema.layerName() != null && !schema.layerName().isBlank())
                    ? schema.layerName().replaceAll("[\\\\/:*?\"<>|]", "_")
                    : "layer_" + (writtenFiles.size() + 1);
            Path outFile = stageDir.resolve(layerName + ".geojson");
            long count = 0L;
            try (OutputStream out = Files.newOutputStream(outFile);
                 JsonGenerator gen = MAPPER.getFactory().createGenerator(out)) {
                gen.writeStartObject();
                gen.writeStringField("type", "FeatureCollection");
                gen.writeStringField("name", layerName);
                if (schema.srid() != null && schema.srid() > 0 && schema.srid() != 4326) {
                    gen.writeObjectFieldStart("crs");
                    gen.writeStringField("type", "name");
                    gen.writeObjectFieldStart("properties");
                    gen.writeStringField("name", "EPSG:" + schema.srid());
                    gen.writeEndObject();
                    gen.writeEndObject();
                }
                gen.writeArrayFieldStart("features");
                while (records.hasNext()) {
                    GisRecord rec = records.next();
                    writeFeature(gen, rec);
                    count++;
                }
                gen.writeEndArray();
                gen.writeEndObject();
                gen.flush();
                writtenFiles.add(outFile);
                return count;
            } catch (IOException e) {
                throw new GisDriverException("写出 GeoJSON 图层 '" + layerName + "' 失败: " + e.getMessage(), e);
            }
        }

        @Override
        public Path finish(GisOutputTarget target) {
            try {
                if (writtenFiles.isEmpty()) {
                    throw new GisDriverException("GeoJSON 未写入任何图层数据");
                }
                if (target.isStream()) {
                    if (writtenFiles.size() == 1) {
                        Files.copy(writtenFiles.get(0), target.outputStream().orElseThrow());
                    } else {
                        ZipUtils.zipDirectory(stageDir, target.outputStream().orElseThrow());
                    }
                    return null;
                }
                Path outPath = target.path().orElseThrow();
                if (target.isZipPath()) {
                    ZipUtils.zipDirectory(stageDir, outPath);
                    return outPath;
                }
                if (writtenFiles.size() == 1) {
                    if (outPath.getParent() != null) {
                        Files.createDirectories(outPath.getParent());
                    }
                    Files.copy(writtenFiles.get(0), outPath, StandardCopyOption.REPLACE_EXISTING);
                    return outPath;
                }
                Files.createDirectories(outPath);
                for (Path f : writtenFiles) {
                    Files.copy(f, outPath.resolve(f.getFileName()), StandardCopyOption.REPLACE_EXISTING);
                }
                return outPath;
            } catch (IOException e) {
                throw new GisDriverException("输出 GeoJSON 产物失败: " + e.getMessage(), e);
            }
        }

        @Override
        public void close() {
        }

        private void writeFeature(JsonGenerator gen, GisRecord rec) throws IOException {
            gen.writeStartObject();
            gen.writeStringField("type", "Feature");
            if (rec.getFid() != null) {
                gen.writeStringField("id", rec.getFid());
            }
            gen.writeFieldName("geometry");
            GeometryCodec.writeGeoJsonGeometry(gen, rec.getGeometry());
            gen.writeObjectFieldStart("properties");
            for (Map.Entry<String, Object> entry : rec.getAttributes().entrySet()) {
                writePropertyValue(gen, entry.getKey(), entry.getValue());
            }
            gen.writeEndObject();
            gen.writeEndObject();
        }

        private void writePropertyValue(JsonGenerator gen, String key, Object val) throws IOException {
            if (val == null) {
                gen.writeNullField(key);
            } else if (val instanceof String s) {
                gen.writeStringField(key, s);
            } else if (val instanceof Integer i) {
                gen.writeNumberField(key, i);
            } else if (val instanceof Long l) {
                gen.writeNumberField(key, l);
            } else if (val instanceof Double d) {
                gen.writeNumberField(key, d);
            } else if (val instanceof Float f) {
                gen.writeNumberField(key, f);
            } else if (val instanceof Boolean b) {
                gen.writeBooleanField(key, b);
            } else if (val instanceof Number n) {
                gen.writeNumberField(key, n.doubleValue());
            } else {
                gen.writeStringField(key, String.valueOf(val));
            }
        }
    }
}
