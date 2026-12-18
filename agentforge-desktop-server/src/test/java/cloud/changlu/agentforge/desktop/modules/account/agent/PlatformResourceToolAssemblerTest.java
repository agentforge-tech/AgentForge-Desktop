package cloud.changlu.agentforge.desktop.modules.account.agent;

import cloud.changlu.agentforge.desktop.modules.account.agent.tools.PlatformResourceToolAssembler;
import cloud.changlu.agentforge.desktop.modules.account.agent.tools.common.PlatformToolContext;
import cloud.changlu.agentforge.desktop.store.DesktopConfigStore.AgentConfig;
import cloud.changlu.agentforge.desktop.store.DesktopConfigStore.PlatformAgentBinding;
import cloud.changlu.agentforge.model.tool.ToolExecutor;
import cloud.changlu.agentforge.model.tool.spec.ToolSpecification;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertTrue;

class PlatformResourceToolAssemblerTest {
    private HttpServer server;
    private String baseUrl;
    private PlatformResourceToolAssembler assembler;

    @BeforeEach
    void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/open/v1/desktop/resources/tools/describe",
                exchange -> {
                    String body =
                            "{\"code\":200,\"data\":["
                                    + "{\"toolName\":\"platform_plugin_get_order\",\"description\":\"plugin\","
                                    + "\"kind\":\"PLUGIN\",\"resourceId\":2001,\"methodId\":11,"
                                    + "\"inputSchema\":{\"type\":\"object\",\"properties\":{}}},"
                                    + "{\"toolName\":\"platform_mcp_3001_search__query\",\"description\":\"mcp\","
                                    + "\"kind\":\"MCP\",\"resourceId\":3001,\"serverId\":21,\"toolKey\":\"query\","
                                    + "\"inputSchema\":{\"type\":\"object\",\"properties\":{}}}"
                                    + "]}";
                    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, bytes.length);
                    try (OutputStream out = exchange.getResponseBody()) {
                        out.write(bytes);
                    }
                });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        assembler = new PlatformResourceToolAssembler(new ObjectMapper());
    }

    @AfterEach
    void tearDown() {
        if (server != null) server.stop(0);
    }

    @Test
    void shouldAssembleAnnotatedAndDynamicPlatformTools() {
        AgentConfig agent = new AgentConfig();
        agent.aid = "local-agent";
        agent.platformAgentBinding = new PlatformAgentBinding();
        agent.platformAgentBinding.configAid = "1-default-desktop";
        agent.platformAgentBinding.configVersion = 3L;
        agent.platformAgentBinding.knowledgeIds.add(101L);
        agent.platformAgentBinding.relAgentAids.add("aid-1");

        PlatformToolContext context =
                new PlatformToolContext(1L, "jwt-token", baseUrl, "1-default-desktop", 3L);

        Map<ToolSpecification, ToolExecutor> tools = assembler.assemble(agent, context);
        Set<String> names =
                tools.keySet().stream().map(ToolSpecification::name).collect(Collectors.toSet());

        assertTrue(names.contains("platform_knowledge_search"));
        assertTrue(names.contains("platform_agent_detail"));
        assertTrue(names.contains("platform_agent_talk"));
        assertTrue(names.contains("platform_plugin_get_order"));
        assertTrue(names.contains("platform_mcp_3001_search__query"));
    }
}
