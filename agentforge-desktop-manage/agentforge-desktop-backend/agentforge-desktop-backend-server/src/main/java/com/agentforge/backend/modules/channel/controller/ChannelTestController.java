package com.agentforge.backend.modules.channel.controller;

import com.agentforge.backend.domain.common.ResponseResult;
import com.agentforge.backend.modules.channel.domain.req.ChannelChatTestReq;
import com.agentforge.backend.modules.channel.domain.vo.ChannelChatTestVo;
import com.agentforge.backend.modules.channel.domain.vo.ChannelModelsVo;
import com.agentforge.backend.modules.channel.domain.vo.ChannelTestVo;
import com.agentforge.backend.modules.channel.service.IChannelService;

import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;

@RestController
public class ChannelTestController {
    @Resource
    private IChannelService channelService;

    @PostMapping("/admin/api/channel/{id}/test")
    public ResponseResult<ChannelTestVo> test(@PathVariable Long id) {
        return ResponseResult.success(channelService.test(id));
    }

    /** 拉取上游模型列表，供连接测试弹窗快速选择模型。 */
    @PostMapping("/admin/api/channel/{id}/models")
    public ResponseResult<ChannelModelsVo> models(@PathVariable Long id) {
        return ResponseResult.success(channelService.models(id));
    }

    /** 指定模型发起一次真实 chat 调用，作为连接测试。 */
    @PostMapping("/admin/api/channel/{id}/chat-test")
    public ResponseResult<ChannelChatTestVo> chatTest(
            @PathVariable Long id, @RequestBody(required = false) ChannelChatTestReq req) {
        return ResponseResult.success(channelService.chatTest(id, req));
    }
}
