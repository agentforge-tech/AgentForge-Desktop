package cloud.changlu.agentforge.desktop.modules.skill.bootstrap;

import cloud.changlu.agentforge.desktop.config.DesktopProperties;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BuiltinSkillInstallerTest {

    @TempDir Path tempDir;

    @Test
    void shouldInstallBuiltinSkillsAndKeepUserSkills() throws Exception {
        DesktopProperties properties = new DesktopProperties();
        properties.setRootDir(tempDir.toString());
        BuiltinSkillInstaller installer = new BuiltinSkillInstaller(properties);

        installer.run(null);

        assertTrue(Files.isRegularFile(tempDir.resolve("skills/ags-open-office-skill/SKILL.md")));
        assertTrue(Files.isRegularFile(tempDir.resolve("skills/ags-open-reach-skill/SKILL.md")));

        Path userSkill = tempDir.resolve("skills/my-user-skill");
        Files.createDirectories(userSkill);
        Files.writeString(
                userSkill.resolve("SKILL.md"),
                "---\nname: my-user-skill\ndescription: user\n---\n");

        installer.run(null);

        assertTrue(Files.isRegularFile(userSkill.resolve("SKILL.md")));
        assertTrue(Files.isRegularFile(tempDir.resolve("skills/ags-open-office-skill/SKILL.md")));
    }

    @Test
    void shouldRemoveObsoleteBuiltinSkill() throws Exception {
        DesktopProperties properties = new DesktopProperties();
        properties.setRootDir(tempDir.toString());
        BuiltinSkillInstaller installer = new BuiltinSkillInstaller(properties);
        installer.run(null);

        Path obsolete = tempDir.resolve("skills/ags-obsolete-skill");
        Files.createDirectories(obsolete);
        Files.writeString(
                obsolete.resolve("SKILL.md"),
                "---\nname: ags-obsolete-skill\ndescription: old\n---\n");
        assertTrue(Files.isDirectory(obsolete));

        installer.run(null);

        assertFalse(Files.exists(obsolete));
        assertTrue(Files.isRegularFile(tempDir.resolve("skills/ags-open-office-skill/SKILL.md")));
    }
}
