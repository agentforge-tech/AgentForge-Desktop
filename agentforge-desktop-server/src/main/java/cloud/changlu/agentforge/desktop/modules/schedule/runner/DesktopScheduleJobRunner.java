package cloud.changlu.agentforge.desktop.modules.schedule.runner;

import cloud.changlu.agentforge.desktop.modules.schedule.service.ScheduledAgentRunService;
import cloud.changlu.agentforge.service.schedule.domain.model.AgentTaskConfModel;
import cloud.changlu.agentforge.service.schedule.domain.vo.JobClient;
import cloud.changlu.agentforge.service.schedule.domain.vo.ScheduleJobRunResultVo;
import cloud.changlu.agentforge.service.schedule.enums.ScheduleRunState;
import cloud.changlu.agentforge.service.schedule.enums.ScheduleTaskTypeEnum;
import cloud.changlu.agentforge.service.schedule.service.ScheduleJobRunner;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 桌面端任务执行器：把到点的调度实例交给本地 Agent 执行。
 *
 * <p>调度内核负责实例生成、分发、状态流转与恢复；本 Runner 只负责「解析 taskConf → 阻塞执行本地 Agent →
 * 映射为统一运行状态」。
 */
@Component
public class DesktopScheduleJobRunner implements ScheduleJobRunner {

    private static final Logger log = LoggerFactory.getLogger(DesktopScheduleJobRunner.class);

    private final ScheduledAgentRunService runService;
    private final ObjectMapper objectMapper;

    public DesktopScheduleJobRunner(
            @Lazy ScheduledAgentRunService runService, ObjectMapper objectMapper) {
        this.runService = runService;
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean supports(Integer taskType) {
        return taskType == null
                || ScheduleTaskTypeEnum.AGENT.getCode().equals(taskType);
    }

    @Override
    public ScheduleJobRunResultVo run(JobClient jobClient) {
        ScheduleJobRunResultVo result = new ScheduleJobRunResultVo();
        result.setSessionId(jobClient == null ? null : jobClient.getApplicationId());
        try {
            AgentTaskConfModel conf = parseConf(jobClient);
            String aid = StringUtils.hasText(conf.getAid()) ? conf.getAid() : jobClient.getAid();
            String prompt = conf.getPointDesc();
            if (!StringUtils.hasText(aid) || !StringUtils.hasText(prompt)) {
                throw new IllegalArgumentException("定时任务缺少 aid 或 pointDesc");
            }
            ScheduledAgentRunService.RunOutcome outcome =
                    runService.runBlocking(
                            jobClient.getTaskId(),
                            aid,
                            prompt,
                            conf.getModelId(),
                            conf.getWorkspaceId());
            result.setSessionId(outcome.getSessionId());
            result.setRes(outcome.isSuccess() ? outcome.getContent() : outcome.getError());
            result.setState(
                    outcome.isSuccess()
                            ? ScheduleRunState.SUCCESS
                            : ScheduleRunState.MODEL_CALL_ERROR);
            return result;
        } catch (Exception e) {
            log.warn(
                    "定时任务执行失败, jobId={}, taskId={}",
                    jobClient == null ? null : jobClient.getJobId(),
                    jobClient == null ? null : jobClient.getTaskId(),
                    e);
            result.setRes(e.getMessage() == null ? "定时任务执行失败" : e.getMessage());
            result.setState(ScheduleRunState.MODEL_CALL_ERROR);
            return result;
        }
    }

    private AgentTaskConfModel parseConf(JobClient jobClient) throws Exception {
        if (jobClient == null || !StringUtils.hasText(jobClient.getTaskConf())) {
            throw new IllegalArgumentException("定时任务执行配置为空");
        }
        return objectMapper.readValue(jobClient.getTaskConf(), AgentTaskConfModel.class);
    }
}
