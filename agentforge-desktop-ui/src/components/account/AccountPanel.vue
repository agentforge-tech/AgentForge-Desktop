<template>
  <div class="platform-account">
    <section v-if="checking || !account.loggedIn" class="account-gate">
      <div v-if="checking" class="account-loading"><i class="el-icon-loading" /> 正在验证登录状态…</div>
      <div v-else class="account-login-card">
        <div class="account-brand">{{ appName }}</div>
        <h1>登录工作台</h1>
        <p class="account-subtitle">登录账号，使用平台内置模型。</p>
        <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />
        <account-login-form :busy="busy" @login="login" />
        <el-button v-if="error" type="text" :disabled="busy" @click="refresh()">重新验证登录状态</el-button>
      </div>
    </section>
    <el-dialog
      title="平台账号"
      :visible="visible && account.loggedIn"
      @close="visible = false"
      width="420px"
      append-to-body
      :close-on-click-modal="true"
    >
      <template v-if="account.loggedIn">
        <div class="account-summary">
          <span class="account-summary-avatar">
            <img v-if="avatarUrl" :src="avatarUrl" alt="" />
            <template v-else>{{ initial }}</template>
          </span>
          <span class="account-summary-name">{{ displayName }}</span>
        </div>
        <p class="account-summary-row">账号：{{ account.user.username }}</p>
        <p class="account-summary-row">使用积分：{{ creditLabel }}</p>
      </template>
      <div class="account-summary-footer">
        <el-button type="text" @click="logout">退出登录</el-button>
      </div>
    </el-dialog>
  </div>
</template>
<script>
import * as api from "../../api/account";
import { setAccountToken, clearAccountToken } from "../../api/client";
import AccountLoginForm from "./AccountLoginForm.vue";
export default {
  components: { AccountLoginForm },
  data: () => ({
    account: { loggedIn: false },
    visible: false,
    busy: false,
    checking: true,
    error: "",
    sessionRevision: 0,
    appName: typeof __APP_NAME__ === "undefined" ? "AgentHub Desktop" : __APP_NAME__,
    timer: null,
  }),
  computed: {
    creditLabel() {
      const c = this.account.credit || {};
      return c.unlimited
        ? "不限积分"
        : `${Math.round(Number(c.creditsBalance || 0))} 积分`;
    },
    displayName() {
      const user = this.account.user || {};
      return user.displayName || user.username || "";
    },
    initial() {
      const name = this.displayName;
      return name ? name.charAt(0).toUpperCase() : "U";
    },
    avatarUrl() {
      const user = this.account.user || {};
      return user.avatar || "";
    },
  },
  created() {
    this.refresh();
    window.addEventListener('platform-account-open', this.openPanel);
    window.addEventListener('platform-account-unauthorized', this.expired);
    this.timer = setInterval(() => { if (this.account.loggedIn && !this.busy) this.refresh(false); }, 60000);
  },
  beforeDestroy() {
    clearInterval(this.timer);
    window.removeEventListener('platform-account-open', this.openPanel);
    window.removeEventListener('platform-account-unauthorized', this.expired);
  },
  methods: {
    // 广播账号状态（带 payload），供工作台左下角账号芯片等处消费
    notify() {
      window.dispatchEvent(
        new CustomEvent('platform-account-changed', { detail: this.account })
      );
    },
    openPanel() {
      if (this.account.loggedIn) this.visible = true;
    },
    changed() {
      this.$emit("authentication-change", this.account.loggedIn === true);
      this.notify();
    },
    async refresh(show = true) {
      const revision = this.sessionRevision;
      try {
        const next = await api.status();
        if (revision !== this.sessionRevision) return;
        const wasLoggedIn = this.account.loggedIn;
        this.account = { ...next, token: undefined, expiresIn: undefined };
        this.error = "";
        if (wasLoggedIn !== next.loggedIn) this.changed();
        else this.notify();
      } catch (e) {
        if (revision !== this.sessionRevision) return;
        this.account = { loggedIn: false };
        this.visible = false;
        this.error = e.message || "无法验证登录，请重试";
        this.changed();
      } finally {
        if (revision === this.sessionRevision) this.checking = false;
      }
    },
    expired() {
      if (!this.account.loggedIn && !this.checking) return;
      ++this.sessionRevision;
      this.account = { loggedIn: false };
      this.visible = false;
      this.error = "登录已失效，请重新登录";
      this.busy = false;
      this.checking = false;
      this.changed();
    },
    async login(credentials) {
      if (this.busy) return;
      const revision = ++this.sessionRevision;
      this.busy = true;
      this.error = "";
      try {
        const next = await api.login(credentials);
        if (revision !== this.sessionRevision) return;
        if (next && next.token) setAccountToken(next.token);
        this.account = { ...next, token: undefined, expiresIn: undefined };
        this.visible = false;
        this.changed();
        this.$message.success("登录成功");
      } catch (e) {
        if (revision !== this.sessionRevision) return;
        this.account = { loggedIn: false };
        this.error = e.message || "登录失败";
        this.changed();
      } finally {
        if (revision === this.sessionRevision) { this.busy = false; this.checking = false; }
      }
    },
    async logout() {
      ++this.sessionRevision;
      clearAccountToken();
      this.account = { loggedIn: false };
      this.visible = false;
      this.changed();
      try { await api.logout(); }
      catch (e) { this.error = e.message || "退出失败，请重试"; }
    },
  },
};
</script>
<style scoped>
.account-gate { position: fixed; inset: 0; display: flex; align-items: center; justify-content: center; padding: 48px 24px; overflow: auto; background: radial-gradient(ellipse at top left, #eaf2ff, #f6f8fc 70%); }
.account-gate::before { content: ''; position: absolute; top: 0; left: 0; right: 0; height: 38px; -webkit-app-region: drag; }
.account-login-card { width: 420px; max-width: 100%; margin: auto; padding: 32px; border: 1px solid #e4eaf3; border-radius: 16px; background: #fff; box-shadow: 0 18px 60px #20395712; }
.account-brand { font-size: 14px; color: #4164a3; font-weight: 650; margin-bottom: 24px; }
h1 { font-size: 25px; margin: 0 0 10px; }
.account-subtitle { margin: 0 0 24px; color: #7d899c; font-size: 14px; }
.account-loading { color: #64748b; font-size: 14px; }
.account-summary { display: flex; align-items: center; gap: 10px; margin: 4px 0 14px; }
.account-summary-avatar { width: 38px; height: 38px; border-radius: 50%; display: flex; align-items: center; justify-content: center; font-size: 16px; font-weight: 650; color: #fff; background: linear-gradient(135deg, #4c7df0, #6f4ff0); overflow: hidden; }
.account-summary-avatar img { width: 100%; height: 100%; object-fit: cover; display: block; }
.account-summary-name { font-size: 15px; font-weight: 600; color: #1f2937; }
.account-summary-row { margin: 8px 0; font-size: 14px; color: #374151; }
.account-summary-row.muted { color: #8a94a6; font-size: 12px; }
.account-summary-footer { margin-top: 8px; text-align: right; }
p { margin: 12px 0; }
</style>
