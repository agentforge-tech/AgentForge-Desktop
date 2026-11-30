package cloud.changlu.agentforge.desktop.modules.session.title;

import cloud.changlu.agentforge.agent.proxy.common.annotation.AiFieldDescription;

/** AgentForge 结构化标题生成结果。 */
public class SessionTitleResult {

    @AiFieldDescription(
            value = "根据用户任务生成的短标题；没有明确任务时返回空字符串",
            example = "重构登录接口")
    private String title;

    public SessionTitleResult() {}

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }
}
