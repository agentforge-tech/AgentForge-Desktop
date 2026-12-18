package cloud.changlu.agentforge.desktop.modules.account.controller;

import cloud.changlu.agentforge.desktop.modules.account.domain.req.AccountKeySetReq;
import cloud.changlu.agentforge.desktop.modules.account.domain.req.AccountLoginReq;
import cloud.changlu.agentforge.desktop.modules.account.domain.req.AccountRegisterReq;
import cloud.changlu.agentforge.desktop.modules.account.domain.req.AccountResetPasswordReq;
import cloud.changlu.agentforge.desktop.modules.account.domain.vo.AccountConfigVo;
import cloud.changlu.agentforge.desktop.modules.account.domain.vo.AccountStatusVo;
import cloud.changlu.agentforge.desktop.modules.account.service.IAccountService;
import cloud.changlu.agentforge.desktop.modules.agent.runtime.AgentRuntimeService;

import com.dtstack.ai.chat.sdk.domain.vo.ApiKeyVo;
import com.dtstack.ai.chat.sdk.domain.vo.CreditVo;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/account")
public class AccountController {
    private final IAccountService account;
    private final AgentRuntimeService runtime;

    public AccountController(IAccountService a, AgentRuntimeService r) {
        account = a;
        runtime = r;
    }

    @GetMapping("/config")
    public AccountConfigVo config() {
        return account.platformConfig();
    }

    @GetMapping("/status")
    public AccountStatusVo status() {
        return account.status();
    }

    @PostMapping("/login")
    public AccountStatusVo login(@RequestBody AccountLoginReq req) {
        AccountStatusVo result = account.login(req);
        runtime.clearAll();
        return result;
    }

    /** 客户端清理本地 Token 后调用；仅清理本地账号资料与运行时缓存。 */
    @PostMapping("/register")
    public void register(@RequestBody AccountRegisterReq req) {
        account.register(req);
    }

    @PostMapping("/send-email-code")
    public void sendEmailCode(
            @RequestParam("email") String email,
            @RequestParam(value = "codeType", required = false) String codeType) {
        account.sendEmailCode(email, codeType);
    }

    @PostMapping("/reset-password")
    public void resetPassword(@RequestBody AccountResetPasswordReq req) {
        account.resetPassword(req);
    }

    @PostMapping("/logout")
    public void logout() {
        account.logout();
        runtime.clearAll();
    }

    @GetMapping("/credit")
    public CreditVo credit() {
        return account.credit();
    }

    @GetMapping("/api-key")
    public ApiKeyVo key() {
        return account.keyInfo();
    }

    @PostMapping("/api-key/reset")
    public void reset() {
        account.resetKey();
        runtime.clearAll();
    }

    @PostMapping("/api-key/set")
    public void set(@RequestBody AccountKeySetReq req) {
        account.setKey(req.apiKey);
        runtime.clearAll();
    }
}
