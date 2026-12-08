# `easy-gis-spring-boot-starter` 架构设计方案

> 归档日期：2026-12-08

## 1. 项目概览与工程坐标

- **定位**：对标 EasyExcel 心智的 **双向 GIS 数据读写（导入 + 导出）Spring Boot Starter**，聚焦「POJO / Map ↔ SHP / GDB / MDB / GPKG / GeoJSON」高效流式转换。
- **JDK 基线**：JDK 17
- **Spring Boot 基线**：Spring Boot 3.3.x（`jakarta.*`，`AutoConfiguration.imports`）
- **构建工具**：Maven 多模块
- **坐标与包名**：
  - `groupId`: `com.yonsion.easygis`
  - `artifactId`: `easy-gis-parent`（项目目录：`easy-gis-spring-boot-starter`）
  - 基础包名：`com.yonsion.easygis`
- **边界原则**：核心层零 `spring-web`、零 JDBC/数据库强依赖；不暴露内置 Web Controller，不维护跨请求 `fileToken`，不内置模板存储仓库；数据库批量读写收口在独立可选模块。

---

## 2. 模块划分

```mermaid
flowchart TD
    Starter["easy-gis-spring-boot-starter"] --> AutoConfig["easy-gis-spring-boot-autoconfigure"]
    Starter --> Core["easy-gis-core"]
    AutoConfig --> Core
    StorageJdbc["easy-gis-storage-jdbc (可选)"] --> Core
    GdalJni["easy-gis-gdal-jni (预留可选)"] --> Core
```

| 模块名 | 职责边界 | 核心依赖约束 |
| --- | --- | --- |
| `easy-gis-core` | `EasyGis` 链式门面、读写驱动 SPI 与默认实现、元数据预览、ECQL/BBox 过滤、CRS 双向转换、四级映射解析、双向 `FieldConverter` SPI、流式分批读写引擎、错误报告、临时文件治理、安全拦截器 SPI | **零 `spring-web`、零 JDBC/数据库依赖** |
| `easy-gis-spring-boot-autoconfigure` | `EasyGisProperties` 配置绑定、`EasyGisTemplate` 及各 SPI Bean 自动装配、可选 `MultipartFile` 适配器（`@ConditionalOnClass`）、定时临时目录兜底清扫 | 依赖 Spring Boot AutoConfigure |
| `easy-gis-spring-boot-starter` | 聚合 Starter（引入 `core` + `autoconfigure`） | 仅传递核心依赖 |
| `easy-gis-storage-jdbc`（可选） | `StorageHandler<T>`（批量写入 + Upsert：`SKIP`/`OVERWRITE`/`ERROR`）、`JdbcBatchSupplier<T>`（流式导出读取）、`SpatialSqlDialect` SPI（内置 PostGIS & MySQL 8 Spatial） | 仅在用户需要内置 JDBC 读写时引入 |
| `easy-gis-gdal-jni`（预留可选） | 基于 GDAL Java JNI 绑定的高性能 `GisDataReader` / `GisDataWriter` 实现 | 需宿主机/镜像预装匹配版本的 `libgdal` |

---

## 3. 双向流式流水线架构

```mermaid
flowchart LR
    subgraph ReadPipeline["导入（Read）流水线"]
        RIn["GisInputSource\n(File/Path/Stream/URL/MultipartFile)"] --> RSec["SecurityInterceptor SPI\n(默认关闭)"]
        RSec --> RTemp["TempWorkspace\n(解压/任务结束即删)"]
        RTemp --> RDriver["GisDataReader SPI\n(GeoTools / Jackcess / GDAL CLI)"]
        RDriver --> RFilter["ECQL + BBox 过滤"]
        RFilter --> RCrs["CrsTransformer SPI"]
        RCrs --> RMap["Mapping + Converter\n(toJava -> POJO/Map)"]
        RMap --> ROut["BatchConsumer<T> / StorageHandler<T>\n(动态 batchSize 或 ALL)"]
        RMap -.-> RErr["FAIL_FAST / SKIP_COLLECT\n(JSON ErrorReport)"]
    end

    subgraph WritePipeline["导出（Write）流水线"]
        WIn["Iterable / Stream / BatchSupplier<T>\n(或 JdbcBatchSupplier)"] --> WMap["Mapping + Converter\n(toGis -> Feature)"]
        WMap --> WCrs["CrsTransformer SPI"]
        WCrs --> WDriver["GisDataWriter SPI\n(GeoTools / GDAL OpenFileGDB / Jackcess)"]
        WDriver --> WPack["Path / OutputStream\n(SHP/GDB 多文件自动打 Zip)"]
        WMap -.-> WErr["FAIL_FAST / SKIP_COLLECT\n(JSON ErrorReport + 字段截断映射)"]
    end
```

---

## 4. 格式读写引擎矩阵（`GisDataReader` / `GisDataWriter` SPI）

| 数据格式 | 导入（Read）默认引擎 | 导出（Write）默认引擎 | 说明与边界 |
| --- | --- | --- | --- |
| **Shapefile** (`.shp`/`.zip`) | 纯 Java（GeoTools） | 纯 Java（GeoTools） | 生产级、零原生依赖；支持 `.cpg` 编码识别/写出、`.prj` 自动生成、10 字节 DBF 字段名治理 |
| **FileGDB** (`.gdb`/`.zip`) | GDAL CLI 流式桥接（`ogrinfo` + `ogr2ogr GeoJSONSeq`） | GDAL 3.6+ CLI（`OpenFileGDB` 写入，支持多图层追加） | 生产级、免 ESRI 商业 SDK、避免 JNI 版本 ABI 冲突与段错误崩溃；预留 JNI 可选模块 |
| **GeoPackage** (`.gpkg`) | 纯 Java（GeoTools） | 纯 Java（GeoTools） | 生产级、零原生依赖，单文件天然支持多图层，现代 GIS 交换首选 |
| **GeoJSON** (`.geojson`/`.json`) | 纯 Java（GeoTools / Jackson） | 纯 Java（GeoTools / Jackson） | 生产级、零原生依赖，Web GIS 友好 |
| **Personal GDB** (`.mdb`) | 纯 Java（Jackcess + ESRI Shape BLOB 解析）为主，GDAL 为备选 | **实验性/可选**：纯 Java（Jackcess + 空白 ArcGIS `.mdb` 模板 + ESRI Shape BLOB 编码） | 导入全平台免 ODBC/mdbtools；导出明确标注兼容边界（常规 GIS 工具/GDAL/QGIS 可读，ArcMap 10.x 复杂拓扑/域/索引建议通过 `GisDataWriter` SPI 桥接 ArcPy/FME） |

---

## 5. 核心子系统设计

### 5.1 元数据预览（前端动态映射 UI 基础）

`EasyGis.metadata(source).preview()` / `gisMetadataService.preview(source)` 返回 `GisDatasetMetadata`：

- `format`：识别的数据格式
- `layers`：`List<GisLayerMetadata>`，每层包含：
  - `layerName`、`geometryColumn`、`geometryType`
  - `featureCount`（要素总数）、`extent`（`BoundingBox`）
  - `crs`（`srid`、`authority`、`name`、`wkt`）
  - `fields`：`List<GisFieldSchema>`（字段名、原始类型、推荐 Java 类型、长度、精度、是否可空）

> Starter 不暴露内置 Web Controller，也不维护跨请求 `fileToken`。业务方可在自有 Controller 中调用预览接口，自行管理跨请求文件暂存与前端交互。

### 5.2 双向四级映射优先级 & 数据模型

- **优先级（由高到低）**：
  1. **运行时显式映射**：前端拖拽传入的 `MappingConfig` 或反序列化加载的 `MappingTemplate`
  2. **编译期注解**：`@GisTable`、`@GisField`、`@GisGeometry`、`@GisId`、`@GisIgnore`
  3. **静态 YAML/JSON 全局配置**
  4. **默认同名匹配**：精确匹配 → 忽略大小写 → 下划线与驼峰互转
- **目标模型**：同时支持强类型 **POJO** 与动态 **`Map<String, Object>`**。
- **几何自动适配**：原生支持 JTS `Geometry`（及 `Point`/`LineString`/`Polygon`/`Multi*` 子类）、WKT `String`、GeoJSON `String`、WKB `byte[]` 双向互转。
- **导入/导出模板（`MappingTemplate`）**：同一份模板同时适用于导入与导出，提供 `MappingTemplateCodec` 支持 **YAML / JSON 双向序列化**，不内置持久化存储。

### 5.3 双向类型转换器 SPI（`FieldConverter<S, T>`）

```java
public interface FieldConverter<S, T> {
    String name();
    boolean supports(Class<?> javaType, Class<?> gisType);
    T convertToJava(S gisValue, ConversionContext context);
    S convertToGis(T javaValue, ConversionContext context);
}
```

- **内置双向转换器**：
  - 日期/时间转换器（多格式解析 + 格式化输出，`LocalDate` / `LocalDateTime` / `Instant` / `Date`）
  - 字符串与编码转换器（`.cpg` / GBK / UTF-8 编码处理）
  - **内联字典双向转换器**：如 `{"1": "农用地", "2": "建设用地"}`，导入时 `"1" → "农用地"`，导出时自动反向 `"农用地" → "1"`
  - 数值、布尔、枚举与几何格式转换器
- **Spring Bean 自动注册**：宿主编写自定义 `FieldConverter`（例如查缓存/数据库的业务字典转换）并声明为 Spring Bean 即可在注解或模板中按名称调用。

### 5.4 坐标系自动转换（`CrsTransformer` SPI）

- **轴序统一**：默认强制经度在前（`forceXY = true`，Lon/Lat）。
- **源 CRS 识别与兜底**：导入时优先读取 `.prj`/内嵌空间参考，缺失时使用配置的 `defaultSourceSrid`（否则按错误处理策略处理）；导出时根据 `sourceSrid`（或几何自带 SRID）转换到 `targetSrid` 并自动写出 `.prj`/空间参考。
- **基准面策略**：默认 `lenient = true` 允许无七参数近似转换；开放 `CrsTransformer` SPI 支持接入自定义七参数或本地 PROJ/GDAL 高精度转换。

### 5.5 过滤器与多图层读写

- **属性过滤（读）**：统一采用标准 **ECQL** 语法（GeoTools ECQL 解析，支持下推的驱动优先下推，其余内存统一评估，全格式一致）。
- **空间过滤（读）**：`BBoxFilter(minX, minY, maxX, maxY, srid)`，自动重投影对齐源坐标系后相交判断。
- **多图层读取**：支持「单图层」、「多图层共享同一映射与 POJO」、「按图层名分别配置独立映射/目标类型/消费者」。
- **多图层写出（对标 EasyExcel 多 Sheet）**：
  - 通过 `try (GisWriter writer = EasyGis.write(out).format(...).build())` 连续调用多次 `writer.write(layerSpec, data)`；
  - 对 GDB / GPKG / MDB 写入同一容器文件的多个图层；
  - 对 Shapefile 自动按图层名生成多组 `.shp/.dbf/.shx/.prj/.cpg` 并统一打包入同一个 `.zip`（或同一目标目录）。

### 5.6 导出专属治理：Shapefile 10 字节字段名限制

DBF 规范限制字段名最长 **10 字节**（UTF-8 中文通常占 3 字节，GBK 占 2 字节）：
- **默认策略 `AUTO_TRUNCATE_DEDUP`**：按目标 `.dbf` 字符集精确按字节安全截断并自动加后缀去重（如 `land_area_1`、`land_area_2`），并在 `ExportResult.fieldNameMapping()` 中返回完整的「原始字段名 → 实际 DBF 字段名」对照表供日志或前端提示。
- **可选策略 `STRICT`**：超长直接抛异常，强制调用方通过 `@GisField` 或 `MappingTemplate` 显式指定短字段名。

### 5.7 流式分批执行、错误报告与治理

- **动态批次控制**：
  - 导入：`batchSize > 0` 按批回调 `BatchConsumer<T>` 后继续读下一批；`readAll()` 一次全读。
  - 导出：支持 `Iterable<T>` / `Stream<T>` 与分批拉取 `BatchSupplier<T>`（分页拉取直到返回空集），边拉边写不爆内存；同步支持 `ProgressListener` 与 `CancellationToken`。
- **错误处理策略**：导入与导出均支持 `FAIL_FAST`（遇错即停）与 `SKIP_COLLECT`（跳过并收集错行明细），最终生成可直接序列化为 JSON 的 `ProcessErrorReport`（含图层、行号/FID、字段名、原始值、错误码、原因及 `maxErrorCollect` 防 OOM 上限）。
- **临时文件治理**：统一临时根目录、每次任务隔离 UUID 目录、`try-with-resources` 任务结束即删、Spring 定时兜底清扫超期孤儿目录。
- **安全防线 SPI（默认全部关闭，按需开启）**：URL 协议与 SSRF 防护、文件大小/类型白名单、Zip 炸弹（压缩比/总解压体积/文件数）与 ZipSlip 路径穿越检查、磁盘配额检查，均以独立 SPI/拦截器实现，通过 `application.yml` 一键开启或由宿主自定义覆盖。

### 5.8 可选模块 `easy-gis-storage-jdbc`

- **写库**：`JdbcBatchStorageHandler<T> implements StorageHandler<T>`，基于 `SpatialSqlDialect` SPI，内置 **PostGIS** 与 **MySQL 8 Spatial**，支持冲突键（`@GisId` 或运行时配置）与 Upsert 策略（`SKIP` / `OVERWRITE` / `ERROR`）。
- **读库导出**：`JdbcBatchSupplier<T>`，基于流式游标/分页从 PostGIS / MySQL 8 空间表读取数据直接喂给 `EasyGis.write(...)`，打通「空间库 → SHP/GDB/GPKG」一键流式导出。

---

## 6. EasyExcel 风格 API 预览

```java
// 1. 元数据预览
GisDatasetMetadata meta = EasyGis.metadata(GisInputSources.fromMultipartFile(file))
        .preview();

// 2. 流式分批导入（也支持注入 EasyGisTemplate 调用以自动装配所有 Spring SPI Bean）
ReadResult readResult = easyGisTemplate.read(GisInputSources.fromUrl(url), LandParcel.class)
        .layer("DLTB")
        .mappingTemplate(MappingTemplateCodec.fromJson(templateJson))
        .targetSrid(4490)
        .cqlFilter("TBMJ > 100")
        .bboxFilter(BBoxFilter.of(113.0, 22.5, 114.5, 23.8, 4490))
        .batchSize(1000) // 或 .readAll()
        .errorStrategy(ErrorStrategy.SKIP_COLLECT)
        .doRead(batch -> landParcelRepository.saveBatch(batch.records()));

// 3. 单图层流式导出（分批拉取防 OOM，输出到 OutputStream 自动打 zip）
WriteResult writeResult = easyGisTemplate.write(outputStream, LandParcel.class)
        .format(GisFormat.SHAPEFILE)
        .layer("DLTB")
        .sourceSrid(4490)
        .targetSrid(4547)
        .charset(StandardCharsets.UTF_8)
        .doWrite(pageIndex -> landParcelRepository.findPage(pageIndex, 1000));

// 4. 多图层导出到同一个 FileGDB / GeoPackage（对标 EasyExcel 多 Sheet）
try (GisWriter writer = easyGisTemplate.write(Path.of("/tmp/export.gdb"))
        .format(GisFormat.FILE_GDB)
        .build()) {
    writer.write(WriteLayerSpec.of("DLTB", LandParcel.class).targetSrid(4490), parcelSupplier);
    writer.write(WriteLayerSpec.of("XZQ", AdminRegion.class).targetSrid(4490), regionSupplier);
}
```

---

## 7. 实施路线图

1. **多模块 Maven 骨架**：`easy-gis-parent` / `core` / `autoconfigure` / `starter` / `storage-jdbc` POM 与统一依赖管理。
2. **Core 核心框架**：`EasyGis` 链式门面、注解体系、四级映射解析、`MappingTemplate` YAML/JSON 编解码、双向 `FieldConverter` SPI、CRS 转换、ECQL/BBox 过滤器、流式读写引擎、错误报告、临时目录治理与安全拦截器 SPI。
3. **读写驱动实现**：GeoTools（SHP / GPKG / GeoJSON 双向读写，含 SHP 10 字节字段名治理）、Jackcess（MDB 读取 + 实验性模板法 MDB 写出与 ESRI Shape BLOB 编解码）、GDAL CLI（FileGDB 双向流式读写）。
4. **AutoConfiguration & Storage-JDBC**：Spring Boot 3 自动装配、`EasyGisTemplate`、`MultipartFile` 条件适配、定时兜底清扫、PostGIS / MySQL 8 双向 JDBC 批量写入与流式导出。
5. **自动化测试与文档**：端到端单元测试覆盖 SHP/GPKG/GeoJSON/MDB 读写闭环、多图层导出、四级映射覆盖、双向字典转换、CRS 转换、ECQL/BBox 过滤、错误收集、SHP 字段截断及 JDBC 方言 SQL 校验。
