package cloud.changlu.agentforge.desktop.config.mybatis;

import org.apache.ibatis.type.TypeHandlerRegistry;
import org.mybatis.spring.boot.autoconfigure.ConfigurationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Date;

/**
 * 桌面 MyBatis 定制：为 SQLite 注册 {@link SqliteDateTypeHandler}。
 *
 * <p>调度模块的 {@link Date} 属性依赖宿主提供 SQLite 文本时间读写能力；不注册会在
 * {@code schedule_task_shade.commit_time} 等列读回时抛 {@code Error parsing time stamp}。
 */
@Configuration
public class DesktopMyBatisConfiguration {

    @Bean
    public ConfigurationCustomizer sqliteDateTypeHandlerCustomizer() {
        return configuration -> {
            TypeHandlerRegistry registry = configuration.getTypeHandlerRegistry();
            registry.register(Date.class, new SqliteDateTypeHandler());
        };
    }
}
