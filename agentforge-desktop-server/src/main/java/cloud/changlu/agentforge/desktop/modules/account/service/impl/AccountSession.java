package cloud.changlu.agentforge.desktop.modules.account.service.impl;

import cloud.changlu.agentforge.desktop.modules.account.factory.AccountSdkClients;
import cloud.changlu.agentforge.desktop.store.DesktopConfigStore.ModelConfig;
import com.agentforge.backend.sdk.domain.vo.UserVo;
import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.Collections;
import java.util.List;

/**
 * 平台账号本地会话：后台地址、JWT、过期时间、用户信息与用户 Key。
 * 经 AccountSessionStore 加密落盘；字段与历史 session.enc 的 JSON 结构一一兼容。
 *
 * @author changlu
 * @date 2026-12-10
 */
class AccountSession {
    public String baseUrl = "";
    public String token = "";
    public volatile long expiresAt;
    public UserVo user;
    public volatile String apiKey = "";

    @JsonIgnore
    private AccountSdkClients clients;

    @JsonIgnore
    List<ModelConfig> models = Collections.emptyList();

    @JsonIgnore
    long modelsFetchedAt;

    synchronized AccountSdkClients clients() {
        if (clients == null) {
            clients = new AccountSdkClients(baseUrl, token);
        }
        return clients;
    }
}
