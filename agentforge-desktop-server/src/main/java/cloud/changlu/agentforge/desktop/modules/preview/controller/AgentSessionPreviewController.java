package cloud.changlu.agentforge.desktop.modules.preview.controller;

import cloud.changlu.agentforge.desktop.modules.preview.domain.req.SessionPreviewQueryReq;
import cloud.changlu.agentforge.desktop.modules.preview.domain.req.SessionPreviewUpsertReq;
import cloud.changlu.agentforge.desktop.modules.preview.domain.vo.SessionPreviewVo;
import cloud.changlu.agentforge.desktop.modules.preview.service.SessionPreviewService;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/agent/sessions/preview")
public class AgentSessionPreviewController {

    private final SessionPreviewService service;

    public AgentSessionPreviewController(SessionPreviewService service) {
        this.service = service;
    }

    @PostMapping("/query")
    public SessionPreviewVo query(@RequestBody SessionPreviewQueryReq req) {
        if (req == null) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        return service.query(req.getSessionId());
    }

    @PostMapping("/upsert")
    public Boolean upsert(@RequestBody SessionPreviewUpsertReq req) {
        if (req == null) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        return service.upsert(req.getSessionId(), req.getPreviewContent());
    }
}
