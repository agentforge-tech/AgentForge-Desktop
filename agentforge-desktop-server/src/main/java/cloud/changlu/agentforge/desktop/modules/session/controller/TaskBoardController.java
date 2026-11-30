package cloud.changlu.agentforge.desktop.modules.session.controller;

import cloud.changlu.agentforge.desktop.modules.session.domain.SessionBoardCountVo;
import cloud.changlu.agentforge.desktop.modules.session.domain.SessionListReq;
import cloud.changlu.agentforge.desktop.modules.session.domain.SessionVo;
import cloud.changlu.agentforge.desktop.modules.session.service.AgentSessionService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 任务看板专属接口。
 *
 * <p>三个列表各自用互斥的状态条件查询；数量统计独立查询，
 * 不依赖列表的加载条数。
 */
@RestController
@RequestMapping("/api/agent/task-board")
public class TaskBoardController {

    private final AgentSessionService sessionService;

    public TaskBoardController(AgentSessionService sessionService) {
        this.sessionService = sessionService;
    }

    /** 第一栏：运行中（status=1），全量。 */
    @PostMapping("/runningList")
    public List<SessionVo> runningList(@RequestBody(required = false) SessionListReq req) {
        SessionListReq query = req == null ? new SessionListReq() : req;
        return sessionService.listRunning(query.getAid());
    }

    /** 第二栏：等待审批（status=5），全量。 */
    @PostMapping("/waitingList")
    public List<SessionVo> waitingList(@RequestBody(required = false) SessionListReq req) {
        SessionListReq query = req == null ? new SessionListReq() : req;
        return sessionService.listWaiting(query.getAid());
    }

    /** 第三栏：已完成（status=0/2/3/4），limit + offset 按需加载。 */
    @PostMapping("/doneList")
    public List<SessionVo> doneList(@RequestBody(required = false) SessionListReq req) {
        SessionListReq query = req == null ? new SessionListReq() : req;
        return sessionService.listDone(query.getAid(), query.getLimit(), query.getOffset());
    }

    /** 四类接口中的独立真实计数，不受已完成栏分页影响。 */
    @PostMapping("/count")
    public SessionBoardCountVo count(@RequestBody(required = false) SessionListReq req) {
        SessionListReq query = req == null ? new SessionListReq() : req;
        return sessionService.boardCount(query.getAid());
    }
}
