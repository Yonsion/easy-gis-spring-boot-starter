# easy-gis-spring-boot-starter

对标 **EasyExcel** 心智的 **JDK 17 / Spring Boot 3.3.x 双向 GIS 数据读写（导入 + 导出）Spring Boot Starter**，聚焦「POJO / Map ↔ Shapefile / FileGDB / GeoPackage / GeoJSON / Personal GDB (`.mdb`)」高效流式转换。

---

## 目录

- [核心特性](#核心特性)
- [模块结构](#模块结构)
- [格式支持与边界矩阵](#格式支持与边界矩阵)
- [快速开始](#快速开始)
  - [1. 环境要求与本地安装](#1-环境要求与本地安装)
  - [2. 引入依赖与 OSGeo 仓库](#2-引入依赖与-osgeo-仓库)
  - [3. 定义实体 POJO 与注解说明](#3-定义实体-pojo-与注解说明)
  - [4. 快速导入与导出](#4-快速导入与导出)
- [核心场景使用指南](#核心场景使用指南)
  - [1. 元数据预览与输入源适配](#1-元数据预览与输入源适配)
  - [2. 动态 Map 模式读写](#2-动态-map-模式读写)
  - [3. 四级映射优先级与双向 MappingTemplate](#3-四级映射优先级与双向-mappingtemplate)
  - [4. 自定义双向 FieldConverter SPI](#4-自定义双向-fieldconverter-spi)
  - [5. 坐标系转换与过滤（ECQL / BBox）](#5-坐标系转换与过滤ecql--bbox)
  - [6. 多图层读写（对标 EasyExcel 多 Sheet）](#6-多图层读写对标-easyexcel-多-sheet)
  - [7. 流式分批、进度监听、取消与错行报告](#7-流式分批进度监听取消与错行报告)
  - [8. Shapefile 10 字节字段名治理](#8-shapefile-10-字节字段名治理)
  - [9. 非 Spring 环境独立使用](#9-非-spring-环境独立使用)
- [可选模块：空间数据库双向集成（easy-gis-storage-jdbc）](#可选模块空间数据库双向集成easy-gis-storage-jdbc)
- [完整配置参考（application.yml）](#完整配置参考applicationyml)
- [安全防线与临时文件治理](#安全防线与临时文件治理)
- [运行联调示例工程（easy-gis-demo）](#运行联调示例工程easy-gis-demo)
- [SPI 扩展点总览](#spi-扩展点总览)
- [构建测试与常见问题（FAQ）](#构建测试与常见问题faq)

---

## 核心特性

- **EasyExcel 风格链式 API + Spring `EasyGisTemplate`**：统一 `metadata(...)` / `read(...)` / `readMap(...)` / `write(...)` / `writeMap(...)` 入口，同时支持强类型 POJO 与动态 `Map<String, Object>`。
- **元数据预览**：解析图层列表、几何类型、要素总数、空间外包范围（Extent）、CRS 空间参考及字段 Schema，直接支撑前端「上传 → 预览字段 → 拖拽绑定 → 导入」动态映射 UI。
- **四级映射优先级 & 双向可复用模板**：运行时显式映射 > 编译期注解 > 静态 YAML/JSON 全局配置 > 默认同名匹配（精确 → 忽略大小写 → 下划线与驼峰互转）；同一份 `MappingTemplate` 可同时用于导入与导出，并支持 JSON / YAML 双向编解码。
- **双向字段转换器 SPI（`FieldConverter`）**：内置日期时间、字符编码、**双向内联字典**（如 `{"1=农用地", "2=建设用地"}`）、数值、布尔、枚举与四格式几何自动适配（JTS `Geometry` / WKT `String` / GeoJSON `String` / WKB `byte[]`）；宿主声明 Spring Bean 即可自动装配。
- **坐标系自动转换（`CrsTransformer` SPI）**：默认 `forceXY = true`（经度在前 Lon/Lat）与 `lenient = true`，支持缺 `.prj` 兜底 `defaultSourceSrid`，内置 `MathTransform` 并发缓存。
- **统一过滤与多图层读写**：标准 **ECQL** 属性过滤 + 跨 CRS 自动重投影对齐的 **BBox** 空间过滤；多图层导入支持按图层名独立指定 POJO 与消费者，多图层导出支持 `try (GisWriter writer = ...)`。
- **Shapefile 10 字节字段名治理**：默认 `AUTO_TRUNCATE_DEDUP` 按目标 `.dbf` 字符集精确按字节截断去重并在 `WriteResult.fieldNameMapping()` 返回完整对照表；另提供 `STRICT` 严格校验模式。
- **流式分批与生产治理**：支持动态 `batchSize` / `readAll()` / `doReadSync()`、`BatchSupplier<T>` 分页防 OOM 导出、`ProgressListener`、`CancellationToken`、`FAIL_FAST` / `SKIP_COLLECT`（带 `maxErrorCollect` 防 OOM 上限的 JSON 错误报告）、任务隔离临时目录即用即删 + 定时孤儿清扫，以及默认全关的可插拔安全防线 SPI。
- **严格模块边界**：`easy-gis-core` **零 `spring-web`、零业务数据库 JDBC 依赖**；`MultipartFile` 仅在类路径存在 `spring-web` 时条件适配；PostGIS / MySQL 8 空间库双向读写收口在独立可选模块 `easy-gis-storage-jdbc`。

---

## 模块结构

| 模块 | 定位与职责 | 是否必选 |
| --- | --- | --- |
| `easy-gis-core` | 核心引擎、注解、四级映射解析、双向转换器、CRS、ECQL/BBox 过滤、五格式读写驱动、临时目录治理与安全拦截器 SPI（**零 `spring-web`、零 JDBC 依赖**） | 核心传递 |
| `easy-gis-spring-boot-autoconfigure` | Spring Boot 3 自动装配、`EasyGisProperties`、`EasyGisTemplate`、`GisMetadataService`、可选 `MultipartFile` 适配与定时临时目录清扫 | 核心传递 |
| `easy-gis-spring-boot-starter` | 开箱即用聚合 Starter（聚合 `core` + `autoconfigure`） | **推荐引入** |
| `easy-gis-storage-jdbc` | `StorageHandler<T>`（批量入库 + Upsert：`SKIP` / `OVERWRITE` / `ERROR`）、`JdbcBatchSupplier<T>`（流式导出读库）、`SpatialSqlDialect` SPI（内置 PostGIS & MySQL 8） | 可选 |
| `easy-gis-demo` | 完整 Spring Boot Web + Swagger UI 联调示例工程，覆盖全部导入导出与格式互转接口 | 示例参考 |

更多架构设计细节请参阅 [docs/design/architecture-design-spec.md](docs/design/architecture-design-spec.md)。

---

## 格式支持与边界矩阵

| 数据格式 | `GisFormat` 枚举 | 导入（Read）默认引擎 | 导出（Write）默认引擎 | 说明与兼容边界 |
| --- | --- | --- | --- | --- |
| **Shapefile** (`.shp` / `.zip`) | `SHAPEFILE` | 纯 Java（GeoTools） | 纯 Java（GeoTools） | 生产级、零原生依赖；支持 `.cpg`/`.prj`、10 字节字段名治理、输出到流或多图层时自动打 `.zip` |
| **GeoPackage** (`.gpkg`) | `GEO_PACKAGE` | 纯 Java（GeoTools） | 纯 Java（GeoTools） | 生产级、零原生依赖；单文件原生支持多图层与标准空间索引 |
| **GeoJSON** (`.geojson` / `.json`) | `GEO_JSON` | 纯 Java（Jackson Streaming + JTS） | 纯 Java（Jackson Streaming + JTS） | 生产级、真流式低内存读写；单文件单图层，多图层自动打包 `.zip` |
| **FileGDB** (`.gdb` / `.zip`) | `FILE_GDB` | GDAL CLI 流式桥接（`ogrinfo` + `ogr2ogr GeoJSONSeq`） | GDAL 3.6+ CLI（`OpenFileGDB` 多图层追加） | 生产级、免 ESRI 商业 SDK 与 JNI 段错误风险；**宿主机需安装 GDAL 3.6+**（确保 `ogrinfo`/`ogr2ogr` 在 `PATH` 中或配置 `easy-gis.gdal.bin-dir`） |
| **Personal GDB** (`.mdb`) | `PERSONAL_GDB` | 纯 Java（Jackcess + ESRI Shape BLOB） | **实验性/可选**：纯 Java（Jackcess + ESRI Shape BLOB） | 导入全平台免 ODBC/mdbtools；导出适用于 GDAL/QGIS/本框架回读，ArcMap 10.x 复杂拓扑/域建议通过 `GisDataWriter` SPI 扩展 |

---

## 快速开始

### 1. 环境要求与本地安装

- **JDK**：17+
- **Spring Boot**：3.3.x（当前基线 `3.3.6`）
- **Maven**：3.9+
- **GDAL（仅使用 FileGDB `.gdb` 时需要）**：3.6+，可通过 `ogrinfo --version` 验证安装。

若尚未发布至私有 Maven 仓库，可先在项目根目录执行本地安装：

```bash
mvn clean install -DskipTests
```

### 2. 引入依赖与 OSGeo 仓库

> 注意：GeoTools 依赖托管在 OSGeo 仓库，请在业务项目 `pom.xml` 或私服镜像中配置 OSGeo 仓库。

```xml
<repositories>
    <repository>
        <id>osgeo</id>
        <name>OSGeo Release Repository</name>
        <url>https://repo.osgeo.org/repository/release/</url>
        <snapshots>
            <enabled>false</enabled>
        </snapshots>
    </repository>
</repositories>

<dependencies>
    <!-- 核心 Starter -->
    <dependency>
        <groupId>com.yonsion.easygis</groupId>
        <artifactId>easy-gis-spring-boot-starter</artifactId>
        <version>0.1.0-SNAPSHOT</version>
    </dependency>

    <!-- 可选：需要内置 PostGIS / MySQL 8 空间表批量入库与流式导出时引入 -->
    <dependency>
        <groupId>com.yonsion.easygis</groupId>
        <artifactId>easy-gis-storage-jdbc</artifactId>
        <version>0.1.0-SNAPSHOT</version>
    </dependency>
</dependencies>
```

### 3. 定义实体 POJO 与注解说明

```java
@GisTable(layer = "DLTB", srid = 4490, charset = "UTF-8")
public class LandParcel {

    @GisId
    @GisField(value = "BSM", order = 1)
    private String id;

    @GisField(value = "XZQDM", converter = "upperTrim", order = 2)
    private String regionCode;

    @GisField(value = "DLBM", aliases = {"LAND_CODE", "dl_code"},
              dictionary = {"1=农用地", "2=建设用地", "3=未利用地"}, order = 3)
    private String landType;

    @GisField(value = "TBMJ", order = 4)
    private Double area;

    @GisField(value = "DCRQ", format = "yyyy-MM-dd", order = 5)
    private LocalDate surveyDate;

    // 几何字段支持 JTS Geometry（Point/Polygon/Multi*）、WKT String、GeoJSON String、WKB byte[]
    @GisGeometry(value = "geom", srid = 4490, format = GeometryFormat.AUTO)
    private Polygon geometry;

    @GisIgnore
    private String transientNote;

    // getter / setter 省略
}
```

#### 注解一览

| 注解 | 作用域 | 核心属性 | 说明 |
| --- | --- | --- | --- |
| `@GisTable` | 类 | `layer`, `srid`, `charset` | 声明默认图层名、默认几何 SRID 与字符编码 |
| `@GisField` | 字段 | `value`, `aliases`, `converter`, `format`, `dictionary`, `ignore`, `length`, `precision`, `nullable`, `order` | 绑定 GIS 属性字段名、备选别名、转换器名、日期格式、双向内联字典及导出 Schema 提示 |
| `@GisGeometry` | 字段 | `value`, `srid`, `format` | 标记几何属性，支持 `AUTO` / `JTS` / `WKT` / `GEOJSON` / `WKB` |
| `@GisId` | 字段 | — | 标记业务主键字段（供 `easy-gis-storage-jdbc` 自动识别 Upsert 冲突键） |
| `@GisIgnore` | 字段 | — | 在导入与导出阶段完全忽略该字段 |

### 4. 快速导入与导出

在 Spring Bean 中直接注入 `EasyGisTemplate` 与 `GisMetadataService`：

```java
@Service
public class ParcelGisService {

    private final EasyGisTemplate easyGisTemplate;
    private final GisMetadataService gisMetadataService;

    public ParcelGisService(EasyGisTemplate easyGisTemplate, GisMetadataService gisMetadataService) {
        this.easyGisTemplate = easyGisTemplate;
        this.gisMetadataService = gisMetadataService;
    }

    /** 1. 上传文件元数据预览 */
    public GisDatasetMetadata preview(MultipartFile file) {
        return gisMetadataService.preview(SpringGisInputSources.fromMultipartFile(file));
    }

    /** 2. 流式分批导入 */
    public ReadResult importParcels(MultipartFile file) {
        return easyGisTemplate.read(SpringGisInputSources.fromMultipartFile(file), LandParcel.class)
                .layer("DLTB")
                .defaultSourceSrid(4490)
                .targetSrid(4490)
                .batchSize(1000)
                .errorStrategy(ErrorStrategy.SKIP_COLLECT)
                .doRead(batch -> saveBatchToDb(batch.records()));
    }

    /** 3. 单图层分页流式导出到 OutputStream（Shapefile/FileGDB 自动打包为 Zip） */
    public WriteResult exportShapefile(OutputStream out) {
        return easyGisTemplate.write(out, LandParcel.class)
                .format(GisFormat.SHAPEFILE)
                .layer("DLTB")
                .sourceSrid(4490)
                .targetSrid(4547)
                .charset(StandardCharsets.UTF_8)
                .doWrite(pageIndex -> queryPage(pageIndex, 1000));
    }
}
```

---

## 核心场景使用指南

### 1. 元数据预览与输入源适配

`GisInputSources` 提供零 `spring-web` 依赖的多来源输入抽象；在 Spring Web 环境下可通过 `SpringGisInputSources` 直接包装 `MultipartFile`：

```java
GisInputSource s1 = GisInputSources.fromPath(Path.of("/data/parcels.zip"));
GisInputSource s2 = GisInputSources.fromFile(new File("/data/parcels.gpkg"));
GisInputSource s3 = GisInputSources.fromBytes(bytes, "parcels.geojson");
GisInputSource s4 = GisInputSources.fromInputStream(inputStream, "parcels.gdb.zip");
GisInputSource s5 = GisInputSources.fromUrl("https://example.com/gis/parcels.zip");
GisInputSource s6 = SpringGisInputSources.fromMultipartFile(multipartFile); // 仅 spring-web 存在时可用

// 预览数据集元数据（图层、字段 Schema、要素数、外包范围、CRS）
GisDatasetMetadata meta = easyGisTemplate.metadata(s1)
        .format(GisFormat.AUTO)
        .charset(Charset.forName("GBK"))
        .preview();
```

### 2. 动态 Map 模式读写

无需预先定义 POJO，可直接读写 `Map<String, Object>`，适合低代码或表结构动态变化的场景：

```java
// 动态导入为 Map
List<Map<String, Object>> rows = easyGisTemplate.readMap(GisInputSources.fromPath(path))
        .layer("DLTB")
        .targetSrid(4490)
        .doReadSync();

// 动态 Map 导出为 GeoPackage
WriteResult result = easyGisTemplate.writeMap(Path.of("/tmp/out.gpkg"))
        .format(GisFormat.GEO_PACKAGE)
        .layer("DLTB")
        .sourceSrid(4490)
        .targetSrid(4490)
        .doWrite(rows);
```

### 3. 四级映射优先级与双向 MappingTemplate

当多种映射规则同时存在时，按以下严格优先级合并生效（高优先级覆盖低优先级）：

1. **运行时显式映射**：`.mappingConfig(...)` / `.mappingTemplate(...)`（典型场景：前端拖拽映射 UI 提交）
2. **编译期注解**：POJO 上的 `@GisTable` / `@GisField` / `@GisGeometry` / `@GisId` / `@GisIgnore`
3. **静态 YAML/JSON 全局配置**：`application.yml` 中的 `easy-gis.mappings.<layerOrClass>`
4. **默认同名匹配**：精确匹配 → 忽略大小写 → 下划线与驼峰互转（如 `land_area` ↔ `landArea`）

同一份 `MappingTemplate` 可保存为 JSON / YAML 并在导入与导出两端双向复用：

```json
{
  "version": "1.0",
  "name": "dltb-template",
  "defaultSourceSrid": 4490,
  "targetSrid": 4490,
  "charset": "UTF-8",
  "geometryField": "geom",
  "fields": [
    { "gisField": "BSM", "javaProperty": "id", "id": true },
    { "gisField": "XZQDM", "javaProperty": "regionCode", "converter": "upperTrim" },
    {
      "gisField": "DLBM",
      "javaProperty": "landType",
      "dictionary": { "1": "农用地", "2": "建设用地", "3": "未利用地" }
    },
    { "gisField": "DCRQ", "javaProperty": "surveyDate", "format": "yyyy-MM-dd" }
  ]
}
```

```java
// JSON / YAML 双向编解码
MappingTemplate template = MappingTemplateCodec.fromJson(templateJson);
String yaml = MappingTemplateCodec.toYaml(template);

// 导入复用模板
easyGisTemplate.read(source, LandParcel.class)
        .mappingTemplate(template)
        .doRead(batch -> handle(batch.records()));

// 导出复用同一份模板（字典自动反向转回编码：农用地 -> 1）
easyGisTemplate.write(outputStream, LandParcel.class)
        .format(GisFormat.GEO_JSON)
        .mappingTemplate(template)
        .doWrite(parcels);
```

### 4. 自定义双向 FieldConverter SPI

实现 `FieldConverter<S, T>` 并注册为 Spring `@Component`，`EasyGisAutoConfiguration` 会自动装配进引擎；随后可通过 `@GisField(converter = "upperTrim")` 或 `MappingTemplate` 中的 `converter` 字段显式引用：

```java
@Component
public class UpperTrimStringConverter implements FieldConverter<Object, String> {

    @Override
    public String name() {
        return "upperTrim";
    }

    @Override
    public boolean supports(Class<?> javaType, Class<?> gisType) {
        // 返回 false 表示仅按 converter 名称显式触发；返回 true 则参与按类型自动匹配
        return false;
    }

    @Override
    public String convertToJava(Object gisValue, ConversionContext context) {
        if (gisValue == null) return null;
        String s = String.valueOf(gisValue).trim();
        return s.isEmpty() ? null : s.toUpperCase(Locale.ROOT);
    }

    @Override
    public Object convertToGis(String javaValue, ConversionContext context) {
        if (javaValue == null) return null;
        String s = javaValue.trim();
        return s.isEmpty() ? null : s.toUpperCase(Locale.ROOT);
    }
}
```

### 5. 坐标系转换与过滤（ECQL / BBox）

- **CRS 转换**：通过 `defaultSourceSrid(...)` 为缺少 `.prj` 或未声明坐标系的源文件指定兜底坐标系；通过 `targetSrid(...)` 自动重投影到目标 SRID（例如 CGCS2000 地理坐标 `4490` ↔ CGCS2000 高斯投影 `4547` / WGS84 `4326` / WebMercator `3857`）。
- **ECQL 属性过滤**：使用 GeoTools 标准 ECQL 语法（如 `TBMJ > 10000 AND DLBM = '1'`）。
- **BBox 空间过滤**：携带 `srid` 时自动重投影对齐源图层 CRS 进行相交过滤；针对 Shapefile / GeoPackage / FileGDB 还会自动下推空间索引或 `-spat` 过滤。

```java
ReadResult res = easyGisTemplate.read(source, LandParcel.class)
        .layer("DLTB")
        .defaultSourceSrid(4490)
        .targetSrid(4547)
        .cqlFilter("TBMJ > 10000 AND DLBM = '1'")
        .bboxFilter(BBoxFilter.of(113.20, 23.05, 113.50, 23.25, 4326))
        .doRead(batch -> saveBatch(batch.records()));
```

### 6. 多图层读写（对标 EasyExcel 多 Sheet）

#### 多图层导入（按图层名分别指定目标 POJO 与消费者）

```java
ReadResult result = easyGisTemplate.read(GisInputSources.fromPath(Path.of("/data/city.gpkg")), Object.class)
        .addLayer(LayerReadSpec.of("DLTB", LandParcel.class)
                .targetSrid(4490)
                .batchSize(1000)
                .consumer(batch -> parcelService.saveBatch(batch.records())))
        .addLayer(LayerReadSpec.of("JCD", SurveyPoint.class)
                .targetSrid(4490)
                .batchSize(500)
                .consumer(batch -> pointService.saveBatch(batch.records())))
        .doRead();
```

#### 多图层导出（`try-with-resources`）

支持将多个不同 POJO / Map 图层写入同一个 `.gpkg`、`.gdb`（或 `.gdb.zip`）、`.shp.zip`、`.mdb` 容器：

```java
WriteResult writeResult;
try (GisWriter writer = easyGisTemplate.write(Path.of("/tmp/export.gpkg"))
        .format(GisFormat.GEO_PACKAGE)
        .charset(StandardCharsets.UTF_8)
        .build()) {
    writer.write(WriteLayerSpec.of("DLTB", LandParcel.class).sourceSrid(4490).targetSrid(4490),
            pageIndex -> parcelService.findPage(pageIndex, 1000));
    writer.write(WriteLayerSpec.of("JCD", SurveyPoint.class).sourceSrid(4490).targetSrid(4490),
            pageIndex -> pointService.findPage(pageIndex, 1000));
    writeResult = writer.finish();
}
```

### 7. 流式分批、进度监听、取消与错行报告

- **分批 / 全量模式**：`.batchSize(1000)` 流式分批消费；`.readAll()` 一次全量作为单批消费；`.doReadSync()` 便捷直接返回 `List<T>`。
- **进度监听与取消**：传入 `ProgressListener` 获取实时处理进度，传入 `CancellationToken` 可在外部线程安全中止长任务。
- **错误策略**：`ErrorStrategy.FAIL_FAST`（遇错立即抛出异常）与 `ErrorStrategy.SKIP_COLLECT`（跳过脏行并收集到 `ProcessErrorReport`，受 `maxErrorCollect` 上限保护防 OOM）。

```java
CancellationToken token = CancellationToken.create();

ReadResult result = easyGisTemplate.read(source, LandParcel.class)
        .batchSize(500)
        .errorStrategy(ErrorStrategy.SKIP_COLLECT)
        .maxErrorCollect(500)
        .progressListener(event -> log.info("图层={} 已处理={} 成功={} 错误={}",
                event.layerName(), event.processedCount(), event.successCount(), event.errorCount()))
        .cancellationToken(token)
        .doRead(batch -> parcelService.saveBatch(batch.records()));

if (result.errorReport().hasErrors()) {
    // 直接输出结构化 JSON 错误报告（含图层名、行号、字段名、原始值与错误原因）
    String errorJson = result.errorReport().toJson();
}
```

### 8. Shapefile 10 字节字段名治理

ESRI Shapefile 的 `.dbf` 规范限制属性字段名最长 **10 字节**（UTF-8 中文通常占 3 字节，GBK 占 2 字节）：

- `ShpFieldNameStrategy.AUTO_TRUNCATE_DEDUP`（默认）：按目标 `.dbf` 字符集精确按字节截断并自动加后缀去重（如 `_1`、`1`），完整对照表记录在 `WriteResult.fieldNameMapping()` 中（`Map<图层名, Map<原字段名, 截断后字段名>>`）。
- `ShpFieldNameStrategy.STRICT`：发现任何超长字段名立即抛出异常，适合严格契约校验。

```java
WriteResult wr = easyGisTemplate.write(outputStream, LandParcel.class)
        .format(GisFormat.SHAPEFILE)
        .charset(StandardCharsets.UTF_8)
        .shpFieldNameStrategy(ShpFieldNameStrategy.AUTO_TRUNCATE_DEDUP)
        .doWrite(parcels);

Map<String, String> dltbMapping = wr.fieldNameMapping().getOrDefault("DLTB", Map.of());
```

### 9. 非 Spring 环境独立使用

`easy-gis-core` 不依赖 Spring 容器，在纯 Java / 批处理 / 单元测试场景可直接使用静态门面 `EasyGis`：

```java
// 元数据预览
GisDatasetMetadata meta = EasyGis.metadata(Path.of("/data/parcels.gpkg")).preview();

// 读取
List<LandParcel> parcels = EasyGis.read(Path.of("/data/parcels.gpkg"), LandParcel.class)
        .targetSrid(4490)
        .doReadSync();

// 导出
EasyGis.write(Path.of("/data/out.geojson"), LandParcel.class)
        .format(GisFormat.GEO_JSON)
        .doWrite(parcels);
```

---

## 可选模块：空间数据库双向集成（`easy-gis-storage-jdbc`）

当需要将导入结果直接写入 **PostGIS（PostgreSQL）** 或 **MySQL 8 Spatial**，或从空间表分页流式导出为 GIS 文件时，引入 `easy-gis-storage-jdbc`。

### 1. 导入并批量 Upsert 入库（`JdbcBatchStorageHandler`）

`StorageHandler<T>` 继承自 `BatchConsumer<T>`，可直接传入 `.doRead(...)`。冲突键支持自动读取 POJO 上的 `@GisId`，或通过 `conflictKeys(...)` 显式覆盖；支持三种冲突策略：
- `UpsertStrategy.ERROR`（默认）：主键冲突直接报错
- `UpsertStrategy.SKIP`：冲突跳过（PostGIS `ON CONFLICT DO NOTHING` / MySQL `INSERT IGNORE`）
- `UpsertStrategy.OVERWRITE`：冲突覆盖更新（PostGIS `ON CONFLICT DO UPDATE` / MySQL `ON DUPLICATE KEY UPDATE`）

```java
JdbcWriteOptions writeOpts = JdbcWriteOptions.builder("t_land_parcel")
        .geometryColumn("geom")
        .targetSrid(4490)
        .conflictKeys("bsm") // 可省略，省略时自动提取 @GisId 字段
        .upsertStrategy(UpsertStrategy.OVERWRITE)
        .build();

StorageHandler<LandParcel> handler = new JdbcBatchStorageHandler<>(
        dataSource, LandParcel.class, writeOpts,
        dialectRegistry, engine.getMappingResolver(), engine.getRecordMapper());

ReadResult readResult = easyGisTemplate.read(source, LandParcel.class)
        .targetSrid(4490)
        .batchSize(1000)
        .doRead(handler);
```

### 2. 从空间表分页流式导出（`JdbcBatchSupplier`）

`JdbcBatchSupplier<T>` 实现 `BatchSupplier<T>`，边查边写防 OOM，可直接传入 `.doWrite(...)`：

```java
JdbcReadOptions readOpts = JdbcReadOptions.builder("t_land_parcel")
        .geometryColumn("geom")
        .whereClause("tbmj > 10000")
        .orderBy("bsm ASC")
        .srid(4490)
        .pageSize(1000)
        .build();

JdbcBatchSupplier<LandParcel> supplier = new JdbcBatchSupplier<>(
        dataSource, LandParcel.class, readOpts,
        dialectRegistry, engine.getMappingResolver(), engine.getRecordMapper());

WriteResult writeResult = easyGisTemplate.write(Path.of("/tmp/parcels.gpkg"), LandParcel.class)
        .format(GisFormat.GEO_PACKAGE)
        .layer("DLTB")
        .sourceSrid(4490)
        .targetSrid(4490)
        .doWrite(supplier);
```

### 3. 扩展其他空间数据库方言

实现 `SpatialSqlDialect` 并声明为 Spring Bean，即可被 `SpatialSqlDialectRegistry` 自动装配，轻松扩展达梦、人大金仓、Oracle Spatial 等数据库。

---

## 完整配置参考（`application.yml`）

```yaml
easy-gis:
  # 统一临时工作空间根目录（默认 ${java.io.tmpdir}/easy-gis）
  temp-dir: ${java.io.tmpdir}/easy-gis

  # 临时目录定时兜底清扫（任务结束本身会立即删除；定时任务用于清理进程异常中断遗留的孤儿目录）
  temp-cleanup:
    enabled: true
    max-age: 2h
    interval: 30m

  # 坐标系转换默认策略
  crs:
    force-xy: true           # 强制经度在前（Lon/Lat），规避 EPSG:4326/4490 轴序反转问题
    lenient: true            # 允许宽松基准面转换（缺少七参数时不报错）
    default-source-srid: 4490 # 缺 .prj 或未声明 CRS 时的兜底源 SRID（可选）

  # 导入默认参数
  read:
    default-batch-size: 1000
    error-strategy: FAIL_FAST # FAIL_FAST | SKIP_COLLECT
    max-error-collect: 1000
    default-charset: UTF-8

  # 导出默认参数
  write:
    error-strategy: FAIL_FAST # FAIL_FAST | SKIP_COLLECT
    max-error-collect: 1000
    default-charset: UTF-8
    shp-field-name-strategy: AUTO_TRUNCATE_DEDUP # AUTO_TRUNCATE_DEDUP | STRICT
    mdb-experimental-write-enabled: true

  # GDAL CLI 配置（用于 FileGDB .gdb 读写）
  gdal:
    bin-dir:                 # 可选：GDAL 可执行文件所在目录（留空则从系统 PATH 查找）
    ogrinfo-path: ogrinfo
    ogr2ogr-path: ogr2ogr
    command-timeout: 10m

  # 第 3 级静态全局字段映射（key 为图层名或 POJO 类名）
  mappings:
    STATIC_PARCEL:
      layer-name: STATIC_PARCEL
      geometry-field: geom
      default-source-srid: 4490
      charset: UTF-8
      fields:
        - gis-field: BSM
          java-property: code
        - gis-field: DLBM
          java-property: category
          dictionary:
            "1": "农用地"
            "2": "建设用地"

  # 安全防线 SPI 配置（所有安全校验默认均为 false，生产环境按需逐项开启）
  security:
    # 1. URL 输入源 SSRF 防护
    url-ssrf-enabled: false
    allowed-schemes: [http, https]
    block-private-networks: true
    allowed-hosts: []

    # 2. 文件大小、格式与扩展名白名单策略
    file-policy-enabled: false
    max-file-size-bytes: 524288000     # 默认 500MB
    allowed-formats: []                # 如 [SHAPEFILE, GEO_PACKAGE, GEO_JSON]
    allowed-extensions: []             # 如 [shp, zip, gpkg, geojson, json, mdb]

    # 3. Zip 炸弹与 ZipSlip 防护（注：路径穿越 ZipSlip 始终在底层强制校验）
    zip-guard-enabled: false
    max-compression-ratio: 100.0
    max-uncompressed-size-bytes: 2147483648 # 默认 2GB
    max-zip-entry-count: 10000

    # 4. 临时目录磁盘配额与剩余空间保护
    disk-quota-enabled: false
    max-temp-dir-bytes: 5368709120     # 默认 5GB
    min-free-disk-bytes: 1073741824    # 默认 1GB
```

---

## 安全防线与临时文件治理

1. **任务隔离与即用即删**：每次读取（解压 Zip、下载 URL、物化流）或导出都会在 `easy-gis.temp-dir` 下创建独立任务子目录，并通过 `try-with-resources` 在任务完成或异常退出时立即递归删除。
2. **定时孤儿清扫**：`TempWorkspaceCleanupLifecycle` 按 `easy-gis.temp-cleanup.interval` 定期清理超过 `max-age` 的遗留临时目录，防止异常宕机导致磁盘占满。
3. **默认不打扰的安全防线**：SSRF、文件策略、Zip 炸弹、磁盘配额四道安全拦截器默认全部关闭（`false`），避免本地联调受阻；线上对外开放上传或 URL 导入时建议开启对应配置，或注册自定义 `SecurityInterceptor` Bean。

---

## 运行联调示例工程（`easy-gis-demo`）

项目内置了完整的 Web 联调工程 `easy-gis-demo`，启动后自带预置示例数据（4 条地块 `DLTB`、3 条监测点 `JCD`、2 条动态记录）与 Swagger UI。

### 启动方式

```bash
# 先将 Starter 模块安装到本地仓库，再启动 Demo
mvn clean install -DskipTests
mvn -pl easy-gis-demo spring-boot:run
```

启动后访问 Swagger UI：[http://localhost:8080/swagger-ui.html](http://localhost:8080/swagger-ui.html)

### 示例接口速查

| 方法与路径 | 说明 |
| --- | --- |
| `POST /api/gis/preview` | 上传任意支持格式文件，预览图层、字段 Schema、范围与 CRS 元数据 |
| `POST /api/gis/parcels/import` | 强类型 POJO 流式导入（支持 ECQL、BBox、CRS 转换、错行收集报告） |
| `GET /api/gis/parcels/export` | 强类型 POJO 单图层分页流式导出（支持 5 种格式与坐标系转换） |
| `POST /api/gis/dynamic/import` | 动态 `Map<String, Object>` 导入（支持 `mappingTemplateJson` 与第 3 级静态映射） |
| `POST /api/gis/dynamic/export` | 动态 `Map<String, Object>` 导出（支持同一份 `MappingTemplate` 双向复用） |
| `GET /api/gis/export/multi-layer` | 多图层联合导出（地块 Polygon + 监测点 WKT Point 写入同一容器） |
| `POST /api/gis/convert` | 五格式互通与坐标系直转（支持单/多图层及属性/空间过滤） |
| `GET /api/gis/parcels` / `points` / `dynamic` | 查询当前内存示例数据 |
| `POST /api/gis/reset` | 一键重置预置示例数据 |

---

## SPI 扩展点总览

在 Spring Boot 环境中，将以下任意接口的实现声明为 Spring Bean 即可自动装配生效：

| SPI 接口 | 模块 | 扩展用途 |
| --- | --- | --- |
| `FieldConverter<S, T>` | `easy-gis-core` | 自定义双向字段值转换器（支持按名称或按类型匹配） |
| `GisDataReader` | `easy-gis-core` | 自定义或替换指定 GIS 格式的读取驱动（如接入 GDAL JNI / 私有格式） |
| `GisDataWriter` | `easy-gis-core` | 自定义或替换指定 GIS 格式的写出驱动（如桥接 ArcPy/FME 写复杂 `.mdb`） |
| `CrsTransformer` | `easy-gis-core` | 自定义坐标系转换器（如接入七参数/格网高精度坐标转换服务） |
| `SecurityInterceptor` | `easy-gis-core` | 自定义安全拦截器（如病毒扫描、租户配额、自定义 URL 校验） |
| `StorageHandler<T>` | `easy-gis-storage-jdbc` | 自定义批量落库实现（如 MyBatis-Plus / JPA / Elasticsearch） |
| `SpatialSqlDialect` | `easy-gis-storage-jdbc` | 扩展其他空间数据库 SQL 方言（如达梦 / 人大金仓 / Oracle Spatial） |

---

## 构建测试与常见问题（FAQ）

### 运行全量测试

```bash
mvn clean test
```

> 说明：若本机未安装 GDAL 3.6+，FileGDB 端到端集成测试会自动按条件跳过，纯 Java 模块（Shapefile / GeoPackage / GeoJSON / Personal GDB / Mapping / CRS / Filter / JDBC / Demo）仍会完整执行。

### 常见问题

1. **Maven 下载 GeoTools 依赖失败**
   - GeoTools 制品托管在 OSGeo 仓库而非 Maven Central，请确保 `pom.xml` 或私服已配置 `https://repo.osgeo.org/repository/release/`。
2. **Shapefile 导入导出中文乱码**
   - 导入时优先读取同目录下的 `.cpg` 文件；若缺失 `.cpg`，可通过 `.charset(Charset.forName("GBK"))` 或配置 `easy-gis.read.default-charset` 指定编码。导出时框架会自动写出配套 `.cpg` 文件。
3. **FileGDB（`.gdb`）读写提示找不到 `ogrinfo` / `ogr2ogr`**
   - 请安装 GDAL 3.6+（Windows 推荐 OSGeo4W 或 Conda `gdal`，Linux 推荐 `gdal-bin`），并将其加入系统 `PATH`，或在 `application.yml` 中配置 `easy-gis.gdal.bin-dir` 指向 GDAL `bin` 目录。
4. **经纬度坐标（EPSG:4326 / EPSG:4490）出现 X/Y 轴反转**
   - 框架默认已开启 `easy-gis.crs.force-xy=true`（统一按经度 X、纬度 Y 处理）；若对接强制 Lat/Lon 轴序的外部系统，可按需将其设为 `false`。
