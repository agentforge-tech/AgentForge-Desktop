package com.agentforge.backend.config;

import com.agentforge.backend.modules.user.service.IUserService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.*;

@Configuration
public class PlatformBootstrap {
    @Bean
    ApplicationRunner platformAdmin(
            IUserService p,
            @Value("${platform.admin-username:}") String user,
            @Value("${platform.admin-password:}") String password) {
        return args -> p.bootstrap(user, password);
    }
}
