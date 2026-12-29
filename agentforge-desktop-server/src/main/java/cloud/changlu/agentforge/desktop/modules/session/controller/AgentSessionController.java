package cloud.changlu.agentforge.desktop.modules.session.controller;

import cloud.changlu.agentforge.desktop.modules.session.domain.SessionChangeTitleReq;
import cloud.changlu.agentforge.desktop.modules.session.domain.SessionContextUpdateReq;
import cloud.changlu.agentforge.desktop.modules.session.domain.SessionForkReq;
import cloud.changlu.agentforge.desktop.modules.session.domain.SessionForkVo;
import cloud.changlu.agentforge.desktop.modules.session.domain.SessionIdReq;
import cloud.changlu.agentforge.desktop.modules.session.domain.SessionListReq;
import cloud.changlu.agentforge.desktop.modules.session.domain.SessionMemoryExportVo;
import cloud.changlu.agentforge.desktop.modules.session.domain.SessionSetTopReq;
import cloud.changlu.agentforge.desktop.modules.session.domain.SessionVo;
import cloud.changlu.agentforge.desktop.modules.session.service.AgentSessionService;
import cloud.changlu.agentforge.desktop.modules.session.service.SessionMemoryExportService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/agent/sessions")
public class AgentSessionController {

    private final AgentSessionService service;
    private final SessionMemoryExportService memoryExportService;

    public AgentSessionController(
            AgentSessionService service, SessionMemoryExportService memoryExportService) {
        this.service = service;
        this.memoryExportService = memoryExportService;
    }

    @PostMapping("/sessionList")
    public List<SessionVo> sessionList(@RequestBody(required = false) SessionListReq req) {
        SessionListReq query = req == null ? new SessionListReq() : req;
        return service.listNormal(query.getAid(), query.getLimit(), query.getOffset());
    }

    @PostMapping("/topList")
    public List<SessionVo> topList(@RequestBody(required = false) SessionListReq req) {
        SessionListReq query = req == null ? new SessionListReq() : req;
        return service.listTop(query.getAid());
    }

    @PostMapping("/detail")
    public SessionVo detail(@RequestBody SessionIdReq req) {
        if (req == null || req.getSessionId() == null) {
            throw new IllegalArgumentException("sessionId 不能为空");
        }
        return service.detail(req.getSessionId());
    }

    @PostMapping("/updateContext")
    public Boolean updateContext(@RequestBody SessionContextUpdateReq req) {
        if (req == null || req.getSessionId() == null) {
            throw new IllegalArgumentException("sessionId 不能为空");
        }
        return service.updateContext(req.getSessionId(), req.getContext());
    }

    @PostMapping("/setTop")
    public Boolean setTop(@RequestBody SessionSetTopReq req) {
        if (req == null || req.getSessionId() == null) {
            throw new IllegalArgumentException("sessionId 不能为空");
        }
        return service.setTop(req.getSessionId(), Boolean.TRUE.equals(req.getIsTop()));
    }

    @PostMapping("/changeTitle")
    public SessionVo changeTitle(@RequestBody SessionChangeTitleReq req) {
        if (req == null) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        return service.changeTitle(req.getSessionId(), req.getTitle());
    }

    @PostMapping("/delete")
    public Boolean delete(@RequestBody SessionIdReq req) {
        if (req == null) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        return service.delete(req.getSessionId());
    }

    /** 导出会话对应的 ai_agent_memory 记忆快照，前端保存为 JSON 文件。 */
    @PostMapping("/exportMemory")
    public SessionMemoryExportVo exportMemory(@RequestBody SessionIdReq req) {
        if (req == null || req.getSessionId() == null) {
            throw new IllegalArgumentException("sessionId 不能为空");
        }
        return memoryExportService.export(req.getSessionId());
    }

    /**
     * 从历史消息复制出一个分支会话。
     *
     * <p>Controller 只做参数校验与编排调用；复制范围、状态判断与记忆初始化全部由 Service 在事务内完成。
     */
    @PostMapping("/fork")
    public SessionForkVo fork(@RequestBody SessionForkReq req) {
        if (req == null || req.getSourceSessionId() == null) {
            throw new IllegalArgumentException("sourceSessionId 不能为空");
        }
        if (req.getSourceMessageId() == null) {
            throw new IllegalArgumentException("sourceMessageId 不能为空");
        }
        return service.forkSession(req.getSourceSessionId(), req.getSourceMessageId());
    }
}
