package cloud.changlu.agentforge.desktop.modules.session.title;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SessionTitleCleanerTest {

    @Test
    public void cleansMarkdownAndPunctuation() {
        assertEquals("梳理订单流程", SessionTitleCleaner.clean("标题：梳理订单流程。"));
        assertEquals("修复登录超时", SessionTitleCleaner.clean("```json\n修复登录超时\n```"));
    }

    @Test
    public void rejectsVagueOrTooShortTitles() {
        assertFalse(SessionTitleCleaner.isValid("新会话"));
        assertFalse(SessionTitleCleaner.isValid("好"));
        assertTrue(SessionTitleCleaner.isValid("重构登录接口"));
    }
}
