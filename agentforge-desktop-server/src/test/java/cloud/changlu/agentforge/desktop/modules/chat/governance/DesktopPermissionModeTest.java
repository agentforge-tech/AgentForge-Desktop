package cloud.changlu.agentforge.desktop.modules.chat.governance;

import cloud.changlu.agentforge.agent.component.governance.permission.domain.PermissionMode;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DesktopPermissionModeTest {

    @Test
    void mapsFrontendModeCodes() {
        assertEquals(DesktopPermissionMode.DEFAULT, DesktopPermissionMode.fromCode(1));
        assertEquals(DesktopPermissionMode.BYPASS, DesktopPermissionMode.fromCode(2));
        assertEquals(1, DesktopPermissionMode.DEFAULT.getCode());
        assertEquals(2, DesktopPermissionMode.BYPASS.getCode());
        assertTrue(DesktopPermissionMode.BYPASS.isBypass());
    }

    @Test
    void unknownOrNullFallsBackToDefault() {
        assertEquals(DesktopPermissionMode.DEFAULT, DesktopPermissionMode.fromCode(null));
        assertEquals(DesktopPermissionMode.DEFAULT, DesktopPermissionMode.fromCode(99));
    }

    @Test
    void resolvesFrameworkPermissionMode() {
        assertEquals(PermissionMode.DEFAULT, DesktopPermissionMode.resolve(1));
        assertEquals(PermissionMode.BYPASS, DesktopPermissionMode.resolve(2));
        assertEquals(PermissionMode.DEFAULT, DesktopPermissionMode.resolve(null));
    }
}
