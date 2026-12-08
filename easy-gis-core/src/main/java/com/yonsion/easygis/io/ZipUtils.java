package com.yonsion.easygis.io;

import com.yonsion.easygis.security.SecurityInterceptorChain;

import java.io.FilterInputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Zip 解压（集成 SecurityInterceptor 的 ZipSlip 与 Zip 炸弹校验钩子）与目录递归打包工具。
 */
public final class ZipUtils {

    private static final int BUFFER_SIZE = 8192;

    private ZipUtils() {
    }

    public static void unzip(Path zipFile, Path targetDir, SecurityInterceptorChain securityChain) throws IOException {
        try (InputStream in = Files.newInputStream(zipFile)) {
            unzip(in, targetDir, securityChain);
        }
    }

    public static void unzip(InputStream zipStream, Path targetDir, SecurityInterceptorChain securityChain) throws IOException {
        Files.createDirectories(targetDir);
        long cumulativeSize = 0L;
        int entryCount = 0;
        byte[] buffer = new byte[BUFFER_SIZE];

        try (ZipInputStream zis = new ZipInputStream(nonClosing(zipStream), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                entryCount++;
                String entryName = entry.getName();
                Path resolved = targetDir.resolve(entryName).normalize();
                long declaredUncompressed = Math.max(0L, entry.getSize());
                long compressedSize = entry.getCompressedSize();

                if (securityChain != null) {
                    securityChain.validateZipEntry(
                            entryName,
                            compressedSize,
                            declaredUncompressed,
                            cumulativeSize + declaredUncompressed,
                            entryCount,
                            targetDir,
                            resolved
                    );
                }

                if (entry.isDirectory()) {
                    Files.createDirectories(resolved);
                } else {
                    if (resolved.getParent() != null) {
                        Files.createDirectories(resolved.getParent());
                    }
                    long actualEntryBytes = 0L;
                    try (OutputStream out = Files.newOutputStream(resolved)) {
                        int len;
                        while ((len = zis.read(buffer)) != -1) {
                            actualEntryBytes += len;
                            cumulativeSize += len;
                            if (securityChain != null) {
                                securityChain.validateZipEntry(
                                        entryName,
                                        compressedSize,
                                        actualEntryBytes,
                                        cumulativeSize,
                                        entryCount,
                                        targetDir,
                                        resolved
                                );
                            }
                            out.write(buffer, 0, len);
                        }
                    }
                }
                zis.closeEntry();
            }
        }
    }

    public static void zipDirectory(Path sourceDir, Path targetZip) throws IOException {
        if (targetZip.getParent() != null) {
            Files.createDirectories(targetZip.getParent());
        }
        try (OutputStream out = Files.newOutputStream(targetZip)) {
            zipDirectory(sourceDir, out);
        }
    }

    public static void zipDirectory(Path sourceDir, OutputStream outputStream) throws IOException {
        Path normalizedRoot = sourceDir.toAbsolutePath().normalize();
        try (ZipOutputStream zos = new ZipOutputStream(nonClosing(outputStream), StandardCharsets.UTF_8);
             Stream<Path> walk = Files.walk(normalizedRoot)) {
            for (Path path : walk.toList()) {
                if (path.equals(normalizedRoot)) {
                    continue;
                }
                String relName = normalizedRoot.relativize(path).toString().replace('\\', '/');
                if (Files.isDirectory(path)) {
                    zos.putNextEntry(new ZipEntry(relName.endsWith("/") ? relName : relName + "/"));
                    zos.closeEntry();
                } else {
                    zos.putNextEntry(new ZipEntry(relName));
                    Files.copy(path, zos);
                    zos.closeEntry();
                }
            }
            zos.finish();
            zos.flush();
        }
    }

    private static InputStream nonClosing(InputStream delegate) {
        return new FilterInputStream(delegate) {
            @Override
            public void close() {
                // 不关闭调用方传入的外部流，仅由 ZipInputStream 自身释放 Inflater 本地资源
            }
        };
    }

    private static OutputStream nonClosing(OutputStream delegate) {
        return new FilterOutputStream(delegate) {
            @Override
            public void write(byte[] b, int off, int len) throws IOException {
                out.write(b, off, len);
            }

            @Override
            public void close() throws IOException {
                // 不关闭调用方传入的外部流，仅 flush 并由 ZipOutputStream 自身释放 Deflater 本地资源
                out.flush();
            }
        };
    }

    public static boolean isZipFile(Path path) {
        if (path == null || !Files.isRegularFile(path)) {
            return false;
        }
        String name = path.getFileName().toString().toLowerCase();
        if (name.endsWith(".zip")) {
            return true;
        }
        try (InputStream in = Files.newInputStream(path)) {
            byte[] header = new byte[4];
            int read = in.read(header);
            return read == 4 && header[0] == 'P' && header[1] == 'K' && header[2] == 3 && header[3] == 4;
        } catch (IOException e) {
            return false;
        }
    }
}
