package cloud.changlu.agentforge.desktop.modules.schedule.config;

import cloud.changlu.agentforge.service.schedule.tool.spi.ScheduleToolPrincipal;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;

import java.util.function.Supplier;

/**
 * 桌面端定时任务 Agent Tool 装配。
 *
 * <p>扫描 {@code agentforge-service-schedule-agent-tool} 的 Bean（能力工厂、周期编译器、事务服务、审批描述器），
 * 并补齐宿主侧唯一扩展点 {@link ScheduleToolPrincipal}。桌面为本地单用户，调度服务的
 * {@code ScheduleAccessControl} 默认实现已固定 userId=1，因此这里不需要切换登录主体。
 */
@Configuration
@ComponentScan(basePackages = "cloud.changlu.agentforge.service.schedule.tool")
public class DesktopScheduleToolConfiguration {

    @Bean
    public ScheduleToolPrincipal desktopScheduleToolPrincipal() {
        return new ScheduleToolPrincipal() {
            @Override
            public <T> T call(Long trustedUserId, Supplier<T> action) {
                return action.get();
            }
        };
    }
}
