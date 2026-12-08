package com.yonsion.easygis.engine;

import com.yonsion.easygis.crs.CrsTransformer;
import com.yonsion.easygis.driver.DriverOptions;
import com.yonsion.easygis.driver.GisDataWriter;
import com.yonsion.easygis.driver.GisWriteSession;
import com.yonsion.easygis.driver.LayerWriteSchema;
import com.yonsion.easygis.driver.WriteSessionOptions;
import com.yonsion.easygis.exception.EasyGisException;
import com.yonsion.easygis.exception.GisConversionException;
import com.yonsion.easygis.io.GisOutputTarget;
import com.yonsion.easygis.io.TempWorkspace;
import com.yonsion.easygis.mapping.MappingResolver;
import com.yonsion.easygis.mapping.RecordMapper;
import com.yonsion.easygis.mapping.ResolvedFieldMapping;
import com.yonsion.easygis.mapping.ResolvedLayerMapping;
import com.yonsion.easygis.model.CrsInfo;
import com.yonsion.easygis.model.ErrorStrategy;
import com.yonsion.easygis.model.GisFormat;
import com.yonsion.easygis.model.GisRecord;
import com.yonsion.easygis.model.ProcessErrorItem;
import com.yonsion.easygis.model.ProcessErrorReport;
import com.yonsion.easygis.model.WriteResult;
import org.locationtech.jts.geom.Geometry;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.stream.Stream;

/**
 * 对标 EasyExcel {@code ExcelWriter} 的多图层流式 GIS 写出器（{@link AutoCloseable}）。
 * 支持在同一次会话中连续调用 {@code write(layerSpec, data)} 写入多个图层，
 * 在 {@link #finish()} 或 {@link #close()} 时完成容器封装/Zip 打包并清理临时工作目录。
 */
public final class GisWriter implements AutoCloseable {

    private final GisFormat format;
    private final GisOutputTarget target;
    private final TempWorkspace workspace;
    private final GisWriteSession session;
    private final MappingResolver mappingResolver;
    private final RecordMapper recordMapper;
    private final CrsTransformer crsTransformer;
    private final DriverOptions driverOptions;
    private final ErrorStrategy errorStrategy;
    private final ProcessErrorReport errorReport;
    private final ProgressListener progressListener;
    private final CancellationToken cancellationToken;

    private final Map<String, Long> layerSuccessCounts = new LinkedHashMap<>();
    private long totalSubmitted = 0L;
    private long totalSuccess = 0L;
    private boolean cancelled = false;
    private boolean finished = false;
    private boolean failed = false;
    private WriteResult result;

    public GisWriter(GisFormat format,
                     GisOutputTarget target,
                     TempWorkspace workspace,
                     GisDataWriter dataWriter,
                     MappingResolver mappingResolver,
                     RecordMapper recordMapper,
                     CrsTransformer crsTransformer,
                     DriverOptions driverOptions,
                     ErrorStrategy errorStrategy,
                     int maxErrorCollect,
                     ProgressListener progressListener,
                     CancellationToken cancellationToken) {
        this.format = format;
        this.target = target;
        this.workspace = workspace;
        this.mappingResolver = mappingResolver;
        this.recordMapper = recordMapper;
        this.crsTransformer = crsTransformer;
        this.driverOptions = driverOptions != null ? driverOptions : DriverOptions.defaults();
        this.errorStrategy = errorStrategy != null ? errorStrategy : ErrorStrategy.FAIL_FAST;
        this.errorReport = new ProcessErrorReport(maxErrorCollect);
        this.progressListener = progressListener;
        this.cancellationToken = cancellationToken;
        this.session = dataWriter.openSession(workspace.directory(),
                new WriteSessionOptions(format, this.driverOptions, crsTransformer));
    }

    /**
     * 从 {@link Iterable} 流式写入一个图层。
     */
    public <T> GisWriter write(WriteLayerSpec<T> layerSpec, Iterable<T> data) {
        Iterator<T> iter = data != null ? data.iterator() : List.<T>of().iterator();
        return writeIterator(layerSpec, iter);
    }

    /**
     * 从 {@link Stream} 流式写入一个图层（执行后自动关闭 Stream）。
     */
    public <T> GisWriter write(WriteLayerSpec<T> layerSpec, Stream<T> stream) {
        if (stream == null) {
            return writeIterator(layerSpec, List.<T>of().iterator());
        }
        try (Stream<T> s = stream) {
            return writeIterator(layerSpec, s.iterator());
        }
    }

    /**
     * 从分页供给器 {@link BatchSupplier} 边拉边写一个图层，防止大表导出 OOM。
     */
    public <T> GisWriter write(WriteLayerSpec<T> layerSpec, BatchSupplier<T> supplier) {
        if (supplier == null) {
            return writeIterator(layerSpec, List.<T>of().iterator());
        }
        Iterator<T> pagedIterator = new Iterator<>() {
            private int pageIndex = 0;
            private Iterator<T> currentBatch = null;
            private boolean exhausted = false;

            @Override
            public boolean hasNext() {
                if (exhausted) {
                    return false;
                }
                while (currentBatch == null || !currentBatch.hasNext()) {
                    if (cancellationToken != null && cancellationToken.isCancelled()) {
                        cancelled = true;
                        exhausted = true;
                        return false;
                    }
                    List<T> batch = supplier.nextBatch(pageIndex++);
                    if (batch == null || batch.isEmpty()) {
                        exhausted = true;
                        return false;
                    }
                    currentBatch = batch.iterator();
                }
                return true;
            }

            @Override
            public T next() {
                if (!hasNext()) {
                    throw new NoSuchElementException();
                }
                return currentBatch.next();
            }
        };
        return writeIterator(layerSpec, pagedIterator);
    }

    private <T> GisWriter writeIterator(WriteLayerSpec<T> layerSpec, Iterator<T> sourceIterator) {
        if (finished) {
            throw new EasyGisException("GisWriter 已结束关闭，无法继续写入图层: " + layerSpec.getLayerName());
        }
        try {
            ResolvedLayerMapping mapping = mappingResolver.resolve(
                    layerSpec.getLayerName(), layerSpec.getSourceType(), layerSpec.getMappingConfig());
            String effectiveLayer = (mapping.layerName() != null && !mapping.layerName().isBlank())
                    ? mapping.layerName() : "layer";
            Charset effectiveCharset = resolveCharset(layerSpec.getCharset(), mapping.charset());
            Integer effectiveSourceSrid = firstNonNull(layerSpec.getSourceSrid(), mapping.defaultSourceSrid());
            Integer effectiveTargetSrid = firstNonNull(layerSpec.getTargetSrid(), mapping.targetSrid(), effectiveSourceSrid);

            LayerWriteSchema schema = buildLayerWriteSchema(
                    effectiveLayer, mapping, layerSpec.getGeometryType(), effectiveTargetSrid, effectiveCharset);

            Iterator<GisRecord> recordStream = new Iterator<>() {
                private GisRecord nextReady;
                private long rowNum = 0L;
                private long layerWritten = 0L;

                @Override
                public boolean hasNext() {
                    if (nextReady != null) {
                        return true;
                    }
                    while (sourceIterator.hasNext()) {
                        if (cancellationToken != null && cancellationToken.isCancelled()) {
                            cancelled = true;
                            return false;
                        }
                        T item = sourceIterator.next();
                        rowNum++;
                        totalSubmitted++;
                        try {
                            GisRecord rec = recordMapper.toGis(item, rowNum, mapping, effectiveSourceSrid, effectiveCharset);
                            if (effectiveTargetSrid != null && effectiveTargetSrid > 0 && rec.getGeometry() != null) {
                                CrsInfo srcCrs = rec.getSourceCrs();
                                if (srcCrs != null && srcCrs.isDefined()) {
                                    Geometry transformed = crsTransformer.transform(rec.getGeometry(), srcCrs, effectiveTargetSrid);
                                    rec.setGeometry(transformed);
                                } else {
                                    rec.getGeometry().setSRID(effectiveTargetSrid);
                                }
                            }
                            nextReady = rec;
                            layerWritten++;
                            if (progressListener != null && layerWritten % 500 == 0) {
                                progressListener.onProgress(new ProgressEvent(
                                        effectiveLayer, rowNum, layerWritten, errorReport.getTotalErrors(), -1L));
                            }
                            return true;
                        } catch (RuntimeException ex) {
                            handleWriteError(effectiveLayer, rowNum, ex);
                        }
                    }
                    return false;
                }

                @Override
                public GisRecord next() {
                    if (!hasNext()) {
                        throw new NoSuchElementException();
                    }
                    GisRecord rec = nextReady;
                    nextReady = null;
                    return rec;
                }
            };

            long writtenCount = session.writeLayer(schema, recordStream);
            totalSuccess += writtenCount;
            layerSuccessCounts.merge(effectiveLayer, writtenCount, Long::sum);
            if (progressListener != null) {
                progressListener.onProgress(new ProgressEvent(
                        effectiveLayer, writtenCount, writtenCount, errorReport.getTotalErrors(), writtenCount));
            }
            return this;
        } catch (Throwable ex) {
            this.failed = true;
            throw ex;
        }
    }

    /**
     * 结束写入、封装最终产物并返回 {@link WriteResult}（含 SHP 字段名截断对照表与错误报告）。
     */
    public WriteResult finish() {
        if (finished) {
            return result;
        }
        finished = true;
        try {
            Path outputPath = session.finish(target);
            Map<String, Map<String, String>> fieldNameMapping = session.fieldNameMapping();
            this.result = new WriteResult(
                    format,
                    outputPath,
                    totalSubmitted,
                    totalSuccess,
                    errorReport.getTotalErrors(),
                    cancelled,
                    layerSuccessCounts,
                    fieldNameMapping,
                    errorReport
            );
            return result;
        } finally {
            try {
                session.close();
            } finally {
                workspace.close();
            }
        }
    }

    public WriteResult getResult() {
        return result;
    }

    @Override
    public void close() {
        if (finished) {
            return;
        }
        if (failed) {
            finished = true;
            try {
                session.close();
            } finally {
                workspace.close();
            }
            return;
        }
        finish();
    }

    private LayerWriteSchema buildLayerWriteSchema(String layerName,
                                                   ResolvedLayerMapping mapping,
                                                   Class<? extends Geometry> explicitGeomType,
                                                   Integer targetSrid,
                                                   Charset charset) {
        Class<? extends Geometry> geomType = explicitGeomType;
        if (geomType == null && mapping.geometryField() != null && mapping.geometryField().javaType() != null
                && Geometry.class.isAssignableFrom(mapping.geometryField().javaType())) {
            @SuppressWarnings("unchecked")
            Class<? extends Geometry> cast = (Class<? extends Geometry>) mapping.geometryField().javaType();
            geomType = cast;
        }
        if (geomType == null) {
            geomType = Geometry.class;
        }
        String wkt = (targetSrid != null && targetSrid > 0 && crsTransformer != null)
                ? crsTransformer.toWkt(targetSrid) : null;

        List<LayerWriteSchema.FieldDef> fields = new ArrayList<>();
        for (ResolvedFieldMapping f : mapping.attributeFields()) {
            // 配置了内联字典或日期格式化时，导出列类型为 String
            Class<?> gisColType = (!f.dictionary().isEmpty() || (f.format() != null && !f.format().isBlank()))
                    ? String.class : f.javaType();
            fields.add(new LayerWriteSchema.FieldDef(
                    f.gisField(), gisColType, f.length(), f.precision(), f.nullable()));
        }
        return new LayerWriteSchema(layerName, mapping.geometryColumn(), geomType, targetSrid, wkt, charset, fields);
    }

    private void handleWriteError(String layerName, long rowNumber, RuntimeException ex) {
        String fieldName = ex instanceof GisConversionException ce ? ce.getFieldName() : null;
        Object rawValue = ex instanceof GisConversionException ce ? ce.getRawValue() : null;
        String code = ex instanceof EasyGisException ege ? ege.getErrorCode() : "WRITE_ERROR";
        errorReport.addError(ProcessErrorItem.of(layerName, rowNumber, String.valueOf(rowNumber), fieldName, rawValue, code, ex.getMessage()));
        if (errorStrategy == ErrorStrategy.FAIL_FAST) {
            throw ex;
        }
    }

    private Charset resolveCharset(Charset explicit, String mappingCharset) {
        if (explicit != null) {
            return explicit;
        }
        if (mappingCharset != null && !mappingCharset.isBlank()) {
            return Charset.forName(mappingCharset);
        }
        return driverOptions.getCharset() != null ? driverOptions.getCharset() : StandardCharsets.UTF_8;
    }

    @SafeVarargs
    private static <T> T firstNonNull(T... values) {
        for (T v : values) {
            if (v != null) {
                return v;
            }
        }
        return null;
    }
}
