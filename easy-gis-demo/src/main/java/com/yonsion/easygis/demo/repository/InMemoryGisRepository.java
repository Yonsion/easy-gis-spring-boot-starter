package com.yonsion.easygis.demo.repository;

import com.yonsion.easygis.converter.GeometryCodec;
import com.yonsion.easygis.demo.model.LandParcel;
import com.yonsion.easygis.demo.model.SurveyPoint;
import jakarta.annotation.PostConstruct;
import org.locationtech.jts.geom.Polygon;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 纯内存 GIS 示例数据仓库（启动自动预置一批珠三角区域 EPSG:4490 地块多边形与监测点数据）。
 */
@Repository
public class InMemoryGisRepository {

    private final Map<String, LandParcel> parcels = new ConcurrentHashMap<>();
    private final Map<String, SurveyPoint> surveyPoints = new ConcurrentHashMap<>();
    private final List<Map<String, Object>> dynamicRecords = new CopyOnWriteArrayList<>();

    @PostConstruct
    public void init() {
        reset();
    }

    public synchronized void reset() {
        parcels.clear();
        surveyPoints.clear();
        dynamicRecords.clear();

        // 预置 4 块珠三角示范地块（EPSG:4490，涵盖农用地/建设用地/未利用地，便于直接测试过滤、字典、CRS 转换与五格式导出）
        addSeedParcel(new LandParcel(
                "DLTB-001",
                "天河示范农田1号",
                "农用地",
                12500.50,
                LocalDate.of(2026, 3, 15),
                " gd-gz-th ",
                polygon("POLYGON ((113.3200 23.1200, 113.3300 23.1200, 113.3300 23.1300, 113.3200 23.1300, 113.3200 23.1200))"),
                "内部种子数据-1"
        ));
        addSeedParcel(new LandParcel(
                "DLTB-002",
                "珠江新城商住地块",
                "建设用地",
                8420.75,
                LocalDate.of(2026, 4, 2),
                "gd-gz-th",
                polygon("POLYGON ((113.3350 23.1150, 113.3450 23.1150, 113.3450 23.1250, 113.3350 23.1250, 113.3350 23.1150))"),
                "内部种子数据-2"
        ));
        addSeedParcel(new LandParcel(
                "DLTB-003",
                "南沙滨海预留地块",
                "未利用地",
                36800.00,
                LocalDate.of(2026, 5, 10),
                "gd-gz-ns",
                polygon("POLYGON ((113.5200 22.7800, 113.5400 22.7800, 113.5400 22.8000, 113.5200 22.8000, 113.5200 22.7800))"),
                "内部种子数据-3"
        ));
        addSeedParcel(new LandParcel(
                "DLTB-004",
                "番禺现代农业园",
                "农用地",
                21450.25,
                LocalDate.of(2026, 6, 1),
                "gd-gz-py",
                polygon("POLYGON ((113.3800 22.9300, 113.3950 22.9300, 113.3950 22.9450, 113.3800 22.9450, 113.3800 22.9300))"),
                "内部种子数据-4"
        ));

        // 预置 3 个野外监测点（EPSG:4490，WKT 字符串几何）
        addSeedPoint(new SurveyPoint(
                "JCD-001", "st-gz-01", 32.5, LocalDate.of(2026, 6, 10),
                "POINT (113.3250 23.1250)"
        ));
        addSeedPoint(new SurveyPoint(
                "JCD-002", "st-gz-02", 18.2, LocalDate.of(2026, 6, 12),
                "POINT (113.3400 23.1200)"
        ));
        addSeedPoint(new SurveyPoint(
                "JCD-003", "st-ns-01", 6.4, LocalDate.of(2026, 6, 18),
                "POINT (113.5300 22.7900)"
        ));

        // 预置 2 条动态 Map 记录（供 /api/gis/dynamic/export 直接开箱导出）
        Map<String, Object> dyn1 = new LinkedHashMap<>();
        dyn1.put("code", "DYN-001");
        dyn1.put("title", "动态示例地块A");
        dyn1.put("category", "农用地");
        dyn1.put("area", 5200.0);
        dyn1.put("geom", "POLYGON ((113.3100 23.1100, 113.3180 23.1100, 113.3180 23.1180, 113.3100 23.1180, 113.3100 23.1100))");
        dynamicRecords.add(dyn1);

        Map<String, Object> dyn2 = new LinkedHashMap<>();
        dyn2.put("code", "DYN-002");
        dyn2.put("title", "动态示例地块B");
        dyn2.put("category", "建设用地");
        dyn2.put("area", 9800.0);
        dyn2.put("geom", "POLYGON ((113.3500 23.1300, 113.3580 23.1300, 113.3580 23.1380, 113.3500 23.1380, 113.3500 23.1300))");
        dynamicRecords.add(dyn2);
    }

    public void saveParcels(List<LandParcel> batch) {
        if (batch == null) {
            return;
        }
        for (LandParcel parcel : batch) {
            String key = (parcel.getId() != null && !parcel.getId().isBlank())
                    ? parcel.getId()
                    : "AUTO-" + UUID.randomUUID().toString().substring(0, 8);
            parcel.setId(key);
            parcels.put(key, parcel);
        }
    }

    public void clearParcels() {
        parcels.clear();
    }

    public List<LandParcel> findAllParcels() {
        List<LandParcel> list = new ArrayList<>(parcels.values());
        list.sort((a, b) -> String.valueOf(a.getId()).compareTo(String.valueOf(b.getId())));
        return list;
    }

    public List<LandParcel> findParcelsPage(int pageIndex, int pageSize) {
        return paginate(findAllParcels(), pageIndex, pageSize);
    }

    public void savePoints(List<SurveyPoint> batch) {
        if (batch == null) {
            return;
        }
        for (SurveyPoint point : batch) {
            String key = (point.getPointId() != null && !point.getPointId().isBlank())
                    ? point.getPointId()
                    : "PT-" + UUID.randomUUID().toString().substring(0, 8);
            point.setPointId(key);
            surveyPoints.put(key, point);
        }
    }

    public List<SurveyPoint> findAllPoints() {
        List<SurveyPoint> list = new ArrayList<>(surveyPoints.values());
        list.sort((a, b) -> String.valueOf(a.getPointId()).compareTo(String.valueOf(b.getPointId())));
        return list;
    }

    public List<SurveyPoint> findPointsPage(int pageIndex, int pageSize) {
        return paginate(findAllPoints(), pageIndex, pageSize);
    }

    public void replaceDynamicRecords(List<Map<String, Object>> records) {
        dynamicRecords.clear();
        if (records != null) {
            dynamicRecords.addAll(records);
        }
    }

    public void appendDynamicRecords(List<Map<String, Object>> records) {
        if (records != null) {
            dynamicRecords.addAll(records);
        }
    }

    public List<Map<String, Object>> findDynamicRecords() {
        return Collections.unmodifiableList(new ArrayList<>(dynamicRecords));
    }

    private void addSeedParcel(LandParcel parcel) {
        parcels.put(parcel.getId(), parcel);
    }

    private void addSeedPoint(SurveyPoint point) {
        surveyPoints.put(point.getPointId(), point);
    }

    private static Polygon polygon(String wkt) {
        Polygon p = (Polygon) GeometryCodec.fromWkt(wkt);
        p.setSRID(4490);
        return p;
    }

    private static <T> List<T> paginate(List<T> all, int pageIndex, int pageSize) {
        int safeSize = Math.max(1, pageSize);
        int from = pageIndex * safeSize;
        if (from >= all.size()) {
            return List.of();
        }
        int to = Math.min(from + safeSize, all.size());
        return all.subList(from, to);
    }
}
