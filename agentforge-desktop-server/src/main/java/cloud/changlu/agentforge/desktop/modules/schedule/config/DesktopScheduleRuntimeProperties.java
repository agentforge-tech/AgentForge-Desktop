package cloud.changlu.agentforge.desktop.modules.schedule.config;

import cloud.changlu.agentforge.service.schedule.runtime.DefaultScheduleRuntime;

/**
 * 桌面端调度运行参数。
 *
 * <p>其余参数与 {@link DefaultScheduleRuntime} 保持一致，仅把「立即生成实例的清理提前量」
 * 设为 0：创建/提交后从当前时刻开始生成实例，不再默认延后 5 分钟。
 */
public class DesktopScheduleRuntimeProperties extends DefaultScheduleRuntime {

    @Override
    public int getCleanupLeadMinutes() {
        return 0;
    }
}
