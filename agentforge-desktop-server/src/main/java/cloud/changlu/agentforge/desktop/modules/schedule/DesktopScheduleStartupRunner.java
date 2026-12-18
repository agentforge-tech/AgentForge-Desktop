package cloud.changlu.agentforge.desktop.modules.schedule;

import cloud.changlu.agentforge.service.schedule.dao.ScheduleJobMapper;
import cloud.changlu.agentforge.service.schedule.domain.pojo.ScheduleJobPojo;
import cloud.changlu.agentforge.service.schedule.service.IJobBuildService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 桌面端启动补偿：应用不常驻，重启后补齐当日/次日调度实例。
 *
 * <p>为避免每次启动都删除并重建当天已执行的实例（造成重复执行），只在该日期「完全没有任何实例」时 才触发生成。这样既能补齐「昨天 22:00
 * 应用已关闭导致今天实例缺失」，又不会破坏已执行历史。
 */
@Component
@Order
public class DesktopScheduleStartupRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DesktopScheduleStartupRunner.class);
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter CYC_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final IJobBuildService jobBuildService;
    private final ScheduleJobMapper scheduleJobMapper;

    public DesktopScheduleStartupRunner(
            IJobBuildService jobBuildService, ScheduleJobMapper scheduleJobMapper) {
        this.jobBuildService = jobBuildService;
        this.scheduleJobMapper = scheduleJobMapper;
    }

    @Override
    public void run(ApplicationArguments args) {
        LocalDate today = LocalDate.now(ZONE);
        prepareIfAbsent(today);
        prepareIfAbsent(today.plusDays(1));
    }

    private void prepareIfAbsent(LocalDate date) {
        String start = date.atStartOfDay().format(CYC_TIME);
        String end = date.plusDays(1).atStartOfDay().format(CYC_TIME);
        List<ScheduleJobPojo> existing = scheduleJobMapper.selectDueJobs(start, end, null, 1);
        if (existing != null && !existing.isEmpty()) {
            return;
        }
        try {
            int count = jobBuildService.buildTargetDayInstances(date);
            if (count > 0) {
                log.info("定时任务启动补偿已生成实例, date={}, count={}", date, count);
            }
        } catch (RuntimeException e) {
            log.warn("定时任务启动补偿失败, date={}", date, e);
        }
    }
}
