package cloud.changlu.agentforge.desktop.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DesktopSystemProxySupportTest {

    private static final String[] KEYS = {
        "http.proxyHost", "http.proxyPort", "https.proxyHost", "https.proxyPort",
        "socksProxyHost", "socksProxyPort", "socksProxyVersion"
    };

    @Test
    void parsesMacScutilEnabledHttpsProxy() {
        String scutil =
                "<dictionary> {\n"
                        + "  ExceptionsList : <array> {\n"
                        + "    0 : localhost,127.*\n"
                        + "  }\n"
                        + "  HTTPEnable : 1\n"
                        + "  HTTPPort : 7891\n"
                        + "  HTTPProxy : 127.0.0.1\n"
                        + "  HTTPSEnable : 1\n"
                        + "  HTTPSPort : 7891\n"
                        + "  HTTPSProxy : 127.0.0.1\n"
                        + "  SOCKSEnable : 1\n"
                        + "  SOCKSPort : 7891\n"
                        + "  SOCKSProxy : 127.0.0.1\n"
                        + "}\n";
        withCleanProxyProperties(
                () -> {
                    assertTrue(DesktopSystemProxySupport.applyMacSystemProxy(scutil));
                    assertEquals("127.0.0.1", System.getProperty("http.proxyHost"));
                    assertEquals("7891", System.getProperty("http.proxyPort"));
                    assertEquals("127.0.0.1", System.getProperty("https.proxyHost"));
                    assertEquals("7891", System.getProperty("https.proxyPort"));
                });
    }

    @Test
    void disabledMacProxyProducesNoConfiguration() {
        String scutil =
                "<dictionary> {\n"
                        + "  FTPPassive : 1\n"
                        + "  HTTPEnable : 0\n"
                        + "  HTTPSEnable : 0\n"
                        + "  ProxyAutoConfigEnable : 0\n"
                        + "  SOCKSEnable : 0\n"
                        + "}\n";
        withCleanProxyProperties(
                () -> {
                    assertFalse(DesktopSystemProxySupport.applyMacSystemProxy(scutil));
                    assertEquals(null, System.getProperty("https.proxyHost"));
                });
    }

    @Test
    void parsesEnvProxyUrlAndSocksUrl() {
        withCleanProxyProperties(
                () -> {
                    assertTrue(
                            DesktopSystemProxySupport.applyProxyUrl(
                                    "http://127.0.0.1:7891"));
                    assertEquals("127.0.0.1", System.getProperty("http.proxyHost"));
                    assertEquals("7891", System.getProperty("https.proxyPort"));
                });
        withCleanProxyProperties(
                () -> {
                    assertTrue(
                            DesktopSystemProxySupport.applyProxyUrl(
                                    "socks5://127.0.0.1:7891"));
                    assertEquals("127.0.0.1", System.getProperty("socksProxyHost"));
                    assertEquals("7891", System.getProperty("socksProxyPort"));
                    assertEquals("5", System.getProperty("socksProxyVersion"));
                });
    }

    private static void withCleanProxyProperties(Runnable action) {
        String[] previous = new String[KEYS.length];
        for (int i = 0; i < KEYS.length; i++) {
            previous[i] = System.getProperty(KEYS[i]);
            System.clearProperty(KEYS[i]);
        }
        try {
            action.run();
        } finally {
            for (int i = 0; i < KEYS.length; i++) {
                if (previous[i] == null) {
                    System.clearProperty(KEYS[i]);
                } else {
                    System.setProperty(KEYS[i], previous[i]);
                }
            }
        }
    }
}
