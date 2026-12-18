package cloud.changlu.agentforge.desktop;

import cloud.changlu.agentforge.desktop.config.DesktopSystemProxySupport;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@MapperScan({
    "cloud.changlu.agentforge.desktop.modules.session.dao",
    "cloud.changlu.agentforge.desktop.modules.chat.dao",
    "cloud.changlu.agentforge.desktop.modules.workspace.dao",
    "cloud.changlu.agentforge.desktop.modules.preview.dao",
    "cloud.changlu.agentforge.desktop.modules.trace.dao"
})
public class AgentForgeDesktopServerApplication {

    public static void main(String[] args) {
        DesktopSystemProxySupport.configure();
        SpringApplication.run(AgentForgeDesktopServerApplication.class, args);
    }
}
