package cloud.changlu.agentforge.desktop.modules.schedule.config;

import cloud.changlu.agentforge.service.schedule.runtime.ScheduleRuntimeProperties;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 桌面端调度运行参数装配。
 *
 * <p>覆盖调度模块自动配置的默认 {@code ScheduleRuntimeProperties}（{@code DefaultScheduleRuntime}）：
 * 其余参数沿用默认值，仅清理提前量为 0。
 */
@Configuration
public class DesktopScheduleRuntimeConfiguration {

    @Bean
    @ConditionalOnMissingBean(ScheduleRuntimeProperties.class)
    public ScheduleRuntimeProperties scheduleRuntimeProperties() {
        return new DesktopScheduleRuntimeProperties();
    }
}
