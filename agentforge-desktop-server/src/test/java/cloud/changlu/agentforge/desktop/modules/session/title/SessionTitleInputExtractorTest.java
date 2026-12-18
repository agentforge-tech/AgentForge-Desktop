package cloud.changlu.agentforge.desktop.modules.session.title;

import cloud.changlu.agentforge.desktop.modules.resource.domain.ResolvedResource;

import org.junit.jupiter.api.Test;

import java.nio.file.Paths;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SessionTitleInputExtractorTest {

    @Test
    public void extractsSemanticContextWithoutAbsolutePath() {
        SessionTitleInput input =
                new SessionTitleInputExtractor()
                        .extract(
                                "分析这份设计文档",
                                "[[agentforge-skill:git%20review:/private/skill.md]] 分析这份设计文档",
                                Collections.singletonList(
                                        new ResolvedResource(
                                                Paths.get("/Users/edy/project/design.md"),
                                                "design.md",
                                                "md",
                                                10L,
                                                "text",
                                                false)));

        assertTrue(input.render().contains("分析这份设计文档"));
        assertTrue(input.render().contains("git review"));
        assertTrue(input.render().contains("design.md"));
        assertFalse(input.render().contains("/Users/edy/project/design.md"));
    }
}
