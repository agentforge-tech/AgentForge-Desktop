package com.agentforge.backend;

import com.agentforge.backend.env.SystemPropertyUtil;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.ComponentScan;

@SpringBootApplication
@ComponentScan(basePackages = {"com.agentforge.backend.*"})
@MapperScan(value = {
        "com.agentforge.backend.modules.*.dao"
})
public class AgentForgeBackendServerApplication {

    /**
     * 自动映射static目录，前端路径只需要直接放入到这个目录下 -> ${usr.dir}/conf/static
     */
    public static void main(String[] args) {
        SystemPropertyUtil.setSystemUserDir();
        new SpringApplicationBuilder(AgentForgeBackendServerApplication.class)
                .properties(
                        "spring.config.location=file:${user.dir.conf}/application.yaml",
                        "spring.web.resources.static-locations=file:${user.dir.conf}/static/"
                )
                .run(args);
    }

}
