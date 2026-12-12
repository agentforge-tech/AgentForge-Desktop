package com.agentforge.backend;

import com.agentforge.backend.env.SystemPropertyUtil;

import org.junit.jupiter.api.BeforeAll;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest(classes = {AgentForgeBackendServerApplication.class})
@TestPropertySource(
        properties = {
            "spring.config.location=file:${user.dir.conf}/application.yaml",
            "spring.web.resources.static-locations=file:${user.dir.conf}/static/"
        })
public abstract class BaseIntegrationTest {

    @BeforeAll
    public static void initEnv() {
        SystemPropertyUtil.setSystemUserDir();
        // 可以在这里添加其他全局初始化逻辑
        System.out.println(
                "Test environment initialized with config path: "
                        + SystemPropertyUtil.getSystemUserDir());
    }
}
