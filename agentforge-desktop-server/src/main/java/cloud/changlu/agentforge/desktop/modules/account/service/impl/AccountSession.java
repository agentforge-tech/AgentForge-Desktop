package cloud.changlu.agentforge.desktop.modules.account.service.impl;

import cloud.changlu.agentforge.desktop.modules.account.factory.AccountSdkClients;
import cloud.changlu.agentforge.desktop.store.DesktopConfigStore.ModelConfig;
import com.agentforge.backend.sdk.domain.vo.UserVo;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.Collections;
import java.util.List;

/**
 * 平台账号本地资料：后台地址、用户信息与用户 Key。
 * 经 AccountSessionStore 加密落盘；平台登录 Token 不在此保存，由客户端持有并随请求携带。
 *
 * @author changlu
 * @date 2026-12-10
 */
@JsonIgnoreProperties(ignoreUnknown = true)
class AccountSession {
    public String baseUrl = "";
    public UserVo user;
    public volatile String apiKey = "";

    /** 平台拒绝当前登录 Token 后置为 false，保留账号资料供同账号重新登录沿用 Key。 */
    @JsonIgnore
    volatile boolean valid = true;

    @JsonIgnore
    private String clientsToken = "";

    @JsonIgnore
    private AccountSdkClients clients;

    @JsonIgnore
    List<ModelConfig> models = Collections.emptyList();

    @JsonIgnore
    long modelsFetchedAt;

    synchronized AccountSdkClients clients(String token) {
        String value = token == null ? "" : token;
        if (clients == null || !value.equals(clientsToken)) {
            clients = new AccountSdkClients(baseUrl, value);
            clientsToken = value;
        }
        return clients;
    }
}
