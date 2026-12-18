package cloud.changlu.agentforge.desktop.modules.skill.bootstrap;

import cloud.changlu.agentforge.desktop.config.DesktopProperties;
import cloud.changlu.agentforge.desktop.modules.skill.util.SkillArchiveExtractor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 内置 Skill 安装器：每次启动主动扫描 classpath:skills/*.zip， 按文件名顺序覆盖安装到全局 Skill 目录。只管理配置前缀（默认 ags-）的目录。 */
@Component
@Order(0)
public class BuiltinSkillInstaller implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BuiltinSkillInstaller.class);
    private static final String LOG = "[builtin-skills] ";
    private static final String LOCK_FILE = ".builtin-skills.lock";
    private static final String STAGING_DIR = ".builtin-skills-staging";
    private static final String ZIP_PATTERN = "classpath*:skills/*.zip";

    private final DesktopProperties properties;

    public BuiltinSkillInstaller(DesktopProperties properties) {
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            sync();
        } catch (Exception e) {
            log.error(LOG + "phase=fail error={}", e.getMessage(), e);
        }
    }

    private void sync() throws IOException {
        String prefix = properties.getSkills().getBuiltinPrefix();
        Path root = properties.globalSkillRoot();
        Files.createDirectories(root);

        try (FileChannel channel =
                        FileChannel.open(
                                root.resolve(LOCK_FILE),
                                StandardOpenOption.CREATE,
                                StandardOpenOption.WRITE);
                FileLock lock = channel.tryLock()) {
            if (lock == null) {
                log.warn(LOG + "phase=skip reason=locked prefix={} root={}", prefix, root);
                return;
            }

            List<Resource> zips = loadZipResources(prefix);
            if (zips.isEmpty()) {
                log.warn(
                        LOG + "phase=skip reason=no-zip prefix={} pattern={}", prefix, ZIP_PATTERN);
                return;
            }

            log.info(LOG + "phase=start prefix={} zips={}", prefix, zips.size());
            Path stagingRoot = root.resolve(STAGING_DIR);
            SkillArchiveExtractor.deleteQuietly(stagingRoot);
            Files.createDirectories(stagingRoot);

            Set<String> expectedNames = new LinkedHashSet<String>();
            try {
                for (Resource zip : zips) {
                    String name = skillName(zip);
                    expectedNames.add(name);
                    installOne(root, stagingRoot, zip, name);
                }
                removeObsolete(root, expectedNames, prefix);
                log.info(LOG + "phase=done installed={} expected={}", zips.size(), expectedNames);
            } finally {
                SkillArchiveExtractor.deleteQuietly(stagingRoot);
            }
        }
    }

    private List<Resource> loadZipResources(String prefix) throws IOException {
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        Resource[] resources = resolver.getResources(ZIP_PATTERN);
        List<Resource> result = new ArrayList<Resource>();
        for (Resource resource : resources) {
            String filename = resource.getFilename();
            if (filename == null || !filename.toLowerCase().endsWith(".zip")) {
                continue;
            }
            String name = filename.substring(0, filename.length() - 4);
            if (name.startsWith(prefix)) {
                result.add(resource);
            }
        }
        Collections.sort(
                result,
                new Comparator<Resource>() {
                    @Override
                    public int compare(Resource a, Resource b) {
                        return filenameOf(a).compareToIgnoreCase(filenameOf(b));
                    }
                });
        return result;
    }

    private void installOne(Path root, Path stagingRoot, Resource zip, String name)
            throws IOException {
        String filename = filenameOf(zip);
        log.info(LOG + "phase=install-start skill={} zip={}", name, filename);
        long start = System.currentTimeMillis();

        Path zipFile = stagingRoot.resolve("zip").resolve(filename);
        Files.createDirectories(zipFile.getParent());
        copy(zip.getInputStream(), zipFile);

        Path extracted = stagingRoot.resolve("extract-" + name);
        SkillArchiveExtractor.extractZip(zipFile, extracted);
        Path skillDir = SkillArchiveExtractor.locateExtractedSkill(extracted);

        Path target = root.resolve(name);
        if (Files.exists(target)) {
            log.info(LOG + "phase=remove-old skill={} target={}", name, target);
            SkillArchiveExtractor.deleteQuietly(target);
        }
        move(skillDir, target);

        if (!Files.isRegularFile(target.resolve(SkillArchiveExtractor.SKILL_FILE))) {
            throw new IOException("内置 Skill 缺少 SKILL.md: " + name);
        }
        log.info(
                LOG + "phase=install-done skill={} elapsedMs={} target={}",
                name,
                System.currentTimeMillis() - start,
                target);
    }

    private void removeObsolete(Path root, Set<String> expectedNames, String prefix) {
        try (java.nio.file.DirectoryStream<Path> children = Files.newDirectoryStream(root)) {
            for (Path child : children) {
                if (!Files.isDirectory(child)) {
                    continue;
                }
                String name = child.getFileName().toString();
                if (!name.startsWith(prefix) || expectedNames.contains(name)) {
                    continue;
                }
                log.info(LOG + "phase=remove-obsolete skill={} path={}", name, child);
                SkillArchiveExtractor.deleteQuietly(child);
            }
        } catch (IOException e) {
            log.warn(LOG + "phase=remove-obsolete-fail error={}", e.getMessage());
        }
    }

    private static String skillName(Resource resource) {
        String filename = filenameOf(resource);
        return filename.substring(0, filename.length() - 4);
    }

    private static String filenameOf(Resource resource) {
        String filename = resource.getFilename();
        return filename == null ? "" : filename;
    }

    private static void copy(InputStream input, Path target) throws IOException {
        try (InputStream in = input;
                OutputStream out = Files.newOutputStream(target)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) >= 0) {
                if (read > 0) {
                    out.write(buffer, 0, read);
                }
            }
        }
    }

    private static void move(Path source, Path target) throws IOException {
        try {
            Files.move(
                    source,
                    target,
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
