package com.yonsion.easygis.io;

import com.yonsion.easygis.exception.GisDriverException;
import com.yonsion.easygis.model.GisFormat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * 综合文件后缀、目录结构、Zip 解压内容及文件魔数自动探测 GIS 数据格式。
 */
public final class FormatDetector {

    private FormatDetector() {
    }

    public static GisFormat detect(Path path, GisFormat hint) {
        if (hint != null && hint != GisFormat.AUTO) {
            return hint;
        }
        if (path == null) {
            throw new GisDriverException("Cannot detect GIS format: path is null");
        }
        String name = path.getFileName() != null ? path.getFileName().toString().toLowerCase(Locale.ROOT) : "";

        if (Files.isDirectory(path)) {
            if (name.endsWith(".gdb") || containsFileEndingWith(path, ".gdbtable")) {
                return GisFormat.FILE_GDB;
            }
            if (containsDirectoryEndingWith(path, ".gdb")) {
                return GisFormat.FILE_GDB;
            }
            if (containsFileEndingWith(path, ".shp")) {
                return GisFormat.SHAPEFILE;
            }
            if (containsFileEndingWith(path, ".gpkg")) {
                return GisFormat.GEO_PACKAGE;
            }
            if (containsFileEndingWith(path, ".mdb")) {
                return GisFormat.PERSONAL_GDB;
            }
            if (containsFileEndingWith(path, ".geojson") || containsFileEndingWith(path, ".json")) {
                return GisFormat.GEO_JSON;
            }
            throw new GisDriverException("Unable to detect GIS format inside directory: " + path);
        }

        if (name.endsWith(".shp")) {
            return GisFormat.SHAPEFILE;
        }
        if (name.endsWith(".gpkg")) {
            return GisFormat.GEO_PACKAGE;
        }
        if (name.endsWith(".geojson") || name.endsWith(".json") || name.endsWith(".geojsonl")) {
            return GisFormat.GEO_JSON;
        }
        if (name.endsWith(".mdb")) {
            return GisFormat.PERSONAL_GDB;
        }

        // 文件魔数头兜底嗅探
        return detectByMagicBytes(path);
    }

    public static GisFormat detectByMagicBytes(Path path) {
        try (InputStream in = Files.newInputStream(path)) {
            byte[] header = new byte[32];
            int n = in.read(header);
            if (n >= 16) {
                String ascii = new String(header, 0, n, StandardCharsets.ISO_8859_1);
                if (ascii.startsWith("SQLite format 3")) {
                    return GisFormat.GEO_PACKAGE;
                }
                if (ascii.contains("Standard Jet DB") || ascii.contains("Standard ACE DB")) {
                    return GisFormat.PERSONAL_GDB;
                }
                // Shapefile 魔数 9994（大端序 0x0000270A）
                if (header[0] == 0x00 && header[1] == 0x00 && header[2] == 0x27 && header[3] == 0x0A) {
                    return GisFormat.SHAPEFILE;
                }
            }
            String trimmed = new String(header, 0, Math.max(0, n), StandardCharsets.UTF_8).trim();
            if (trimmed.startsWith("{") || trimmed.startsWith("\u001E{")) {
                return GisFormat.GEO_JSON;
            }
        } catch (IOException ignored) {
        }
        throw new GisDriverException("Unable to detect GIS format for file: " + path);
    }

    public static Path resolvePrimaryTarget(Path unpackedOrRawPath, GisFormat format) {
        if (!Files.isDirectory(unpackedOrRawPath)) {
            return unpackedOrRawPath;
        }
        return switch (format) {
            case FILE_GDB -> {
                String name = unpackedOrRawPath.getFileName().toString().toLowerCase(Locale.ROOT);
                if (name.endsWith(".gdb") || containsDirectFileEndingWith(unpackedOrRawPath, ".gdbtable")) {
                    yield unpackedOrRawPath;
                }
                yield findFirstDirectoryEndingWith(unpackedOrRawPath, ".gdb", unpackedOrRawPath);
            }
            case GEO_PACKAGE -> findFirstFileEndingWith(unpackedOrRawPath, ".gpkg", unpackedOrRawPath);
            case PERSONAL_GDB -> findFirstFileEndingWith(unpackedOrRawPath, ".mdb", unpackedOrRawPath);
            case GEO_JSON -> {
                Path geojson = findFirstFileEndingWith(unpackedOrRawPath, ".geojson", null);
                yield geojson != null ? geojson : findFirstFileEndingWith(unpackedOrRawPath, ".json", unpackedOrRawPath);
            }
            case SHAPEFILE -> unpackedOrRawPath; // 目录内可能包含多个 .shp 图层
            default -> unpackedOrRawPath;
        };
    }

    private static boolean containsDirectFileEndingWith(Path dir, String suffix) {
        try (Stream<Path> list = Files.list(dir)) {
            return list.filter(Files::isRegularFile)
                    .anyMatch(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(suffix));
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean containsFileEndingWith(Path dir, String suffix) {
        try (Stream<Path> walk = Files.walk(dir, 4)) {
            return walk.filter(Files::isRegularFile)
                    .anyMatch(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(suffix));
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean containsDirectoryEndingWith(Path dir, String suffix) {
        try (Stream<Path> walk = Files.walk(dir, 4)) {
            return walk.filter(Files::isDirectory)
                    .anyMatch(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(suffix));
        } catch (IOException e) {
            return false;
        }
    }

    private static Path findFirstDirectoryEndingWith(Path dir, String suffix, Path fallback) {
        try (Stream<Path> walk = Files.walk(dir, 4)) {
            List<Path> found = walk.filter(Files::isDirectory)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(suffix))
                    .toList();
            return found.isEmpty() ? fallback : found.get(0);
        } catch (IOException e) {
            return fallback;
        }
    }

    private static Path findFirstFileEndingWith(Path dir, String suffix, Path fallback) {
        try (Stream<Path> walk = Files.walk(dir, 4)) {
            List<Path> found = walk.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(suffix))
                    .toList();
            return found.isEmpty() ? fallback : found.get(0);
        } catch (IOException e) {
            return fallback;
        }
    }
}
