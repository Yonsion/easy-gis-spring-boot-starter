package com.yonsion.easygis.engine;

import com.yonsion.easygis.crs.CrsTransformer;
import com.yonsion.easygis.driver.CloseableIterator;
import com.yonsion.easygis.driver.DriverOptions;
import com.yonsion.easygis.driver.DriverReadRequest;
import com.yonsion.easygis.driver.DriverRegistry;
import com.yonsion.easygis.driver.GisDataReader;
import com.yonsion.easygis.exception.EasyGisException;
import com.yonsion.easygis.exception.GisConversionException;
import com.yonsion.easygis.filter.BBoxFilterEvaluator;
import com.yonsion.easygis.filter.EcqlFilterEvaluator;
import com.yonsion.easygis.filter.GisReadFilter;
import com.yonsion.easygis.io.GisInputSource;
import com.yonsion.easygis.io.TempWorkspaceManager;
import com.yonsion.easygis.mapping.MappingResolver;
import com.yonsion.easygis.mapping.RecordMapper;
import com.yonsion.easygis.mapping.ResolvedLayerMapping;
import com.yonsion.easygis.model.CrsInfo;
import com.yonsion.easygis.model.ErrorStrategy;
import com.yonsion.easygis.model.GisBatch;
import com.yonsion.easygis.model.GisDatasetMetadata;
import com.yonsion.easygis.model.GisFormat;
import com.yonsion.easygis.model.GisLayerMetadata;
import com.yonsion.easygis.model.GisRecord;
import com.yonsion.easygis.model.ProcessErrorItem;
import com.yonsion.easygis.model.ProcessErrorReport;
import com.yonsion.easygis.model.ReadResult;
import com.yonsion.easygis.security.SecurityInterceptorChain;
import org.locationtech.jts.geom.Geometry;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 同步流式 GIS 导入执行引擎：
 * 负责串联 安全校验 -> 临时目录解压 -> 驱动流式读 -> ECQL/BBox 过滤 -> CRS 转换 -> 四级映射/转换 -> 动态分批回调 -> 错误报告。
 */
public class GisReadExecutor {

    private final DriverRegistry driverRegistry;
    private final MappingResolver mappingResolver;
    private final RecordMapper recordMapper;
    private final CrsTransformer crsTransformer;
    private final TempWorkspaceManager workspaceManager;
    private final SecurityInterceptorChain securityChain;

    public GisReadExecutor(DriverRegistry driverRegistry,
                           MappingResolver mappingResolver,
                           RecordMapper recordMapper,
                           CrsTransformer crsTransformer,
                           TempWorkspaceManager workspaceManager,
                           SecurityInterceptorChain securityChain) {
        this.driverRegistry = driverRegistry;
        this.mappingResolver = mappingResolver;
        this.recordMapper = recordMapper;
        this.crsTransformer = crsTransformer;
        this.workspaceManager = workspaceManager;
        this.securityChain = securityChain;
    }

    /**
     * 预览数据集元数据（图层、字段 Schema、要素总数、范围、CRS）。
     */
    public GisDatasetMetadata previewMetadata(GisInputSource source,
                                              GisFormat explicitFormat,
                                              DriverOptions driverOptions) {
        try (InputSourceMaterializer.MaterializedSource mat = InputSourceMaterializer.materialize(
                source, explicitFormat, workspaceManager, securityChain)) {
            GisDataReader reader = driverRegistry.getReader(mat.format());
            return reader.readMetadata(mat.resolvedPath(), driverOptions);
        }
    }

    /**
     * 按多个 {@link LayerReadSpec} 顺序流式执行导入（兼容单图层、多图层共享映射及按图层独立映射/目标类型）。
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public ReadResult execute(GisInputSource source,
                              GisFormat explicitFormat,
                              List<LayerReadSpec<?>> specs,
                              int defaultBatchSize,
                              boolean readAllMode,
                              ErrorStrategy errorStrategy,
                              int maxErrorCollect,
                              Integer globalDefaultSourceSrid,
                              DriverOptions driverOptions,
                              ProgressListener progressListener,
                              CancellationToken cancellationToken) {
        ErrorStrategy strategy = errorStrategy != null ? errorStrategy : ErrorStrategy.FAIL_FAST;
        ProcessErrorReport errorReport = new ProcessErrorReport(maxErrorCollect);
        Map<String, Long> layerSuccessCounts = new LinkedHashMap<>();

        long totalRead = 0L;
        long totalFilteredOut = 0L;
        long totalSuccess = 0L;
        boolean cancelled = false;

        try (InputSourceMaterializer.MaterializedSource mat = InputSourceMaterializer.materialize(
                source, explicitFormat, workspaceManager, securityChain)) {
            GisDataReader reader = driverRegistry.getReader(mat.format());
            GisDatasetMetadata metadata = reader.readMetadata(mat.resolvedPath(), driverOptions);

            for (LayerReadSpec<?> rawSpec : specs) {
                if (cancellationToken != null && cancellationToken.isCancelled()) {
                    cancelled = true;
                    break;
                }
                LayerReadSpec spec = rawSpec;
                String requestedLayer = spec.getLayerName();
                GisLayerMetadata layerMeta = metadata.findLayer(requestedLayer).orElse(null);
                String actualLayerName = layerMeta != null ? layerMeta.layerName()
                        : (requestedLayer != null ? requestedLayer : "");
                long totalEstimate = layerMeta != null ? layerMeta.featureCount() : -1L;

                ResolvedLayerMapping resolvedMapping = mappingResolver.resolve(
                        actualLayerName, spec.getTargetType(), spec.getMappingConfig());

                Charset effectiveCharset = resolveCharset(spec.getCharset(), resolvedMapping.charset(), driverOptions);
                Integer effectiveDefaultSourceSrid = firstNonNull(
                        spec.getDefaultSourceSrid(), resolvedMapping.defaultSourceSrid(), globalDefaultSourceSrid);
                Integer effectiveTargetSrid = firstNonNull(spec.getTargetSrid(), resolvedMapping.targetSrid());

                GisReadFilter filter = spec.getFilter();
                EcqlFilterEvaluator ecqlEval = filter.hasCql() ? EcqlFilterEvaluator.compile(filter.cqlFilter()) : null;

                CrsInfo metaCrs = (layerMeta != null && layerMeta.crs() != null && layerMeta.crs().isDefined())
                        ? layerMeta.crs()
                        : (effectiveDefaultSourceSrid != null && effectiveDefaultSourceSrid > 0
                        ? CrsInfo.ofSrid(effectiveDefaultSourceSrid) : CrsInfo.unknown());
                BBoxFilterEvaluator bboxEval = filter.hasBBox()
                        ? BBoxFilterEvaluator.prepare(filter.bboxFilter(), metaCrs, crsTransformer) : null;

                DriverOptions layerDriverOpts = overrideCharset(driverOptions, effectiveCharset);
                DriverReadRequest readReq = new DriverReadRequest(
                        actualLayerName,
                        bboxEval != null ? bboxEval.getAlignedEnvelope() : null,
                        filter.cqlFilter(),
                        layerDriverOpts
                );

                int effectiveBatchSize = readAllMode ? Integer.MAX_VALUE
                        : (spec.getBatchSize() != null && spec.getBatchSize() > 0 ? spec.getBatchSize() : Math.max(1, defaultBatchSize));

                long layerSuccess = 0L;
                long layerProcessed = 0L;
                int batchIndex = 0;
                List<Object> batchBuffer = new ArrayList<>(Math.min(effectiveBatchSize, 4096));

                try (CloseableIterator<GisRecord> iterator = reader.openLayer(mat.resolvedPath(), readReq)) {
                    while (iterator.hasNext()) {
                        if (cancellationToken != null && cancellationToken.isCancelled()) {
                            cancelled = true;
                            break;
                        }
                        GisRecord record = iterator.next();
                        totalRead++;
                        layerProcessed++;

                        // 1. 属性与空间过滤（全驱动统一求值）
                        if (ecqlEval != null && !ecqlEval.matches(record)) {
                            totalFilteredOut++;
                            continue;
                        }
                        if (bboxEval != null && !bboxEval.matches(record.getGeometry())) {
                            totalFilteredOut++;
                            continue;
                        }

                        // 2. 坐标系重投影 + 映射/双向字段转换
                        try {
                            CrsInfo recordCrs = record.getSourceCrs();
                            if ((recordCrs == null || !recordCrs.isDefined())
                                    && effectiveDefaultSourceSrid != null && effectiveDefaultSourceSrid > 0) {
                                recordCrs = CrsInfo.ofSrid(effectiveDefaultSourceSrid);
                                record.setSourceCrs(recordCrs);
                            }
                            if (effectiveTargetSrid != null && effectiveTargetSrid > 0 && record.getGeometry() != null) {
                                Geometry transformed = crsTransformer.transform(record.getGeometry(), recordCrs, effectiveTargetSrid);
                                record.setGeometry(transformed);
                            }
                            Object mapped = recordMapper.toJava(record, resolvedMapping, effectiveCharset);
                            batchBuffer.add(mapped);
                            layerSuccess++;
                            totalSuccess++;

                            if (!readAllMode && batchBuffer.size() >= effectiveBatchSize) {
                                emitBatch(spec.getConsumer(), actualLayerName, batchIndex++, batchBuffer);
                                batchBuffer.clear();
                                notifyProgress(progressListener, actualLayerName, layerProcessed, layerSuccess,
                                        errorReport.getTotalErrors(), totalEstimate);
                            }
                        } catch (RuntimeException ex) {
                            handleRecordError(strategy, errorReport, actualLayerName, record.getRowNumber(), record.getFid(), ex);
                        }
                    }
                }

                // 吐出尾批（或 readAll 模式下的全量单批）
                if (!batchBuffer.isEmpty()) {
                    emitBatch(spec.getConsumer(), actualLayerName, batchIndex, batchBuffer);
                    batchBuffer.clear();
                }
                layerSuccessCounts.put(actualLayerName, layerSuccess);
                notifyProgress(progressListener, actualLayerName, layerProcessed, layerSuccess,
                        errorReport.getTotalErrors(), totalEstimate);
            }

            return new ReadResult(
                    mat.format(),
                    totalRead,
                    totalFilteredOut,
                    totalSuccess,
                    errorReport.getTotalErrors(),
                    cancelled,
                    layerSuccessCounts,
                    errorReport
            );
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void emitBatch(BatchConsumer consumer, String layerName, int batchIndex, List<Object> items) {
        if (consumer != null && !items.isEmpty()) {
            consumer.accept(new GisBatch(layerName, batchIndex, new ArrayList<>(items)));
        }
    }

    private void handleRecordError(ErrorStrategy strategy,
                                   ProcessErrorReport report,
                                   String layerName,
                                   long rowNumber,
                                   String fid,
                                   RuntimeException ex) {
        String fieldName = ex instanceof GisConversionException ce ? ce.getFieldName() : null;
        Object rawValue = ex instanceof GisConversionException ce ? ce.getRawValue() : null;
        String code = ex instanceof EasyGisException ege ? ege.getErrorCode() : "RECORD_ERROR";
        report.addError(ProcessErrorItem.of(layerName, rowNumber, fid, fieldName, rawValue, code, ex.getMessage()));
        if (strategy == ErrorStrategy.FAIL_FAST) {
            throw ex;
        }
    }

    private void notifyProgress(ProgressListener listener,
                                String layerName,
                                long processed,
                                long success,
                                long errors,
                                long totalEstimate) {
        if (listener != null) {
            listener.onProgress(new ProgressEvent(layerName, processed, success, errors, totalEstimate));
        }
    }

    private Charset resolveCharset(Charset explicit, String mappingCharset, DriverOptions options) {
        if (explicit != null) {
            return explicit;
        }
        if (mappingCharset != null && !mappingCharset.isBlank()) {
            return Charset.forName(mappingCharset);
        }
        return options != null ? options.getCharset() : StandardCharsets.UTF_8;
    }

    private DriverOptions overrideCharset(DriverOptions base, Charset charset) {
        DriverOptions b = base != null ? base : DriverOptions.defaults();
        return DriverOptions.builder()
                .charset(charset)
                .gdalBinDir(b.getGdalBinDir())
                .ogrinfoPath(b.getOgrinfoPath())
                .ogr2ogrPath(b.getOgr2ogrPath())
                .commandTimeout(b.getCommandTimeout())
                .shpFieldNameStrategy(b.getShpFieldNameStrategy())
                .mdbExperimentalWriteEnabled(b.isMdbExperimentalWriteEnabled())
                .build();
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
