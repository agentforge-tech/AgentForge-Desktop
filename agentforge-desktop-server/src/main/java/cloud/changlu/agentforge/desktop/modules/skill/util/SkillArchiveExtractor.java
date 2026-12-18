package cloud.changlu.agentforge.desktop.modules.skill.util;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Skill ZIP 解压工具：手动导入与内置 Skill 安装共用同一套安全校验。 */
public final class SkillArchiveExtractor {

    public static final String SKILL_FILE = "SKILL.md";
    public static final long MAX_IMPORT_BYTES = 100L * 1024L * 1024L;
    public static final int MAX_IMPORT_FILES = 2000;

    private static final int BUFFER_SIZE = 8192;

    private SkillArchiveExtractor() {}

    public static void extractZip(Path zipFile, Path destination) throws IOException {
        try (InputStream input = Files.newInputStream(zipFile)) {
            extractZip(input, destination);
        }
    }

    public static void extractZip(InputStream zipStream, Path destination) throws IOException {
        Files.createDirectories(destination);
        long totalBytes = 0L;
        int fileCount = 0;
        byte[] buffer = new byte[BUFFER_SIZE];
        try (ZipInputStream input = new ZipInputStream(zipStream)) {
            ZipEntry entry;
            while ((entry = input.getNextEntry()) != null) {
                String entryName = entry.getName().replace('\\', '/');
                if (entryName.startsWith("/") || entryName.indexOf('\0') >= 0) {
                    throw new IOException("ZIP 包含非法路径");
                }
                Path target = destination.resolve(entryName).normalize();
                if (!target.startsWith(destination)) {
                    throw new IOException("ZIP 包含路径穿越内容");
                }
                if (entry.isDirectory()) {
                    if (!isJunk(entryName)) {
                        Files.createDirectories(target);
                    }
                } else {
                    if (isJunk(entryName)) {
                        continue;
                    }
                    fileCount++;
                    if (fileCount > MAX_IMPORT_FILES) {
                        throw new IOException("Skill ZIP 文件数超过限制");
                    }
                    Path parent = target.getParent();
                    if (parent != null) {
                        Files.createDirectories(parent);
                    }
                    try (OutputStream output = Files.newOutputStream(target)) {
                        int read;
                        while ((read = input.read(buffer)) >= 0) {
                            if (read == 0) {
                                continue;
                            }
                            totalBytes += read;
                            if (totalBytes > MAX_IMPORT_BYTES) {
                                throw new IOException("Skill ZIP 解压后超过大小限制");
                            }
                            output.write(buffer, 0, read);
                        }
                    }
                }
                input.closeEntry();
            }
        }
    }

    /** 兼容 SKILL.md 位于 ZIP 根目录或唯一顶层目录的常见打包方式。 */
    public static Path locateExtractedSkill(Path extraction) throws IOException {
        if (Files.isRegularFile(extraction.resolve(SKILL_FILE))) {
            return extraction;
        }
        List<Path> candidates = new ArrayList<Path>();
        try (DirectoryStream<Path> children = Files.newDirectoryStream(extraction)) {
            for (Path child : children) {
                if (Files.isDirectory(child) && Files.isRegularFile(child.resolve(SKILL_FILE))) {
                    candidates.add(child);
                }
            }
        }
        if (candidates.size() != 1) {
            throw new IllegalArgumentException("Skill ZIP 必须在根目录或唯一顶层目录中包含 SKILL.md");
        }
        return candidates.get(0);
    }

    public static String sha256(Path file) throws IOException {
        try (InputStream input = Files.newInputStream(file)) {
            return sha256(input);
        }
    }

    public static String sha256(InputStream input) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[BUFFER_SIZE];
            int read;
            while ((read = input.read(buffer)) >= 0) {
                if (read > 0) {
                    digest.update(buffer, 0, read);
                }
            }
            byte[] bytes = digest.digest();
            StringBuilder result = new StringBuilder(bytes.length * 2);
            for (byte value : bytes) {
                result.append(String.format("%02x", value));
            }
            return result.toString();
        } catch (Exception e) {
            throw new IOException("计算 SHA-256 失败", e);
        }
    }

    public static void deleteQuietly(Path root) {
        if (root == null || !Files.exists(root)) {
            return;
        }
        try {
            Files.walkFileTree(
                    root,
                    new SimpleFileVisitor<Path>() {
                        @Override
                        public FileVisitResult visitFile(Path file, BasicFileAttributes attrs)
                                throws IOException {
                            Files.deleteIfExists(file);
                            return FileVisitResult.CONTINUE;
                        }

                        @Override
                        public FileVisitResult postVisitDirectory(Path dir, IOException exc)
                                throws IOException {
                            Files.deleteIfExists(dir);
                            return FileVisitResult.CONTINUE;
                        }
                    });
        } catch (IOException ignored) {
        }
    }

    private static boolean isJunk(String entryName) {
        return entryName.endsWith("/.DS_Store")
                || entryName.endsWith(".DS_Store")
                || entryName.startsWith("__MACOSX/");
    }
}
