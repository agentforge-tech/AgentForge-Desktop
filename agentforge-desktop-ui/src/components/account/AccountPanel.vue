<template>
  <div class="platform-account">
    <section v-if="checking || !account.loggedIn" class="account-gate">
      <div v-if="checking" class="account-loading"><i class="el-icon-loading" /> 正在验证登录状态…</div>
      <div v-else class="account-auth-shell">

        <aside class="account-auth-showcase">
          <div class="account-showcase-brand">
            <img class="account-showcase-logo" src="/logo.png" alt="" />
            <div>
              <div class="account-showcase-title">{{ appName }}</div>
              <div class="account-showcase-subtitle">本地 AI Agent 工作台</div>
            </div>
          </div>

          <div class="account-showcase-body">
            <h1 class="account-showcase-heading">登录 AgentHub，<br />开始本地 Agent 工作台</h1>
            <p class="account-showcase-desc">
              平台模型、Agent 与内置 Skills 可直接在本地工作台使用。
            </p>

            <ul class="account-showcase-features">
              <li>
                <div class="account-showcase-feature-head">
                  <span class="account-showcase-icon">
                    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                      <rect x="4" y="7" width="16" height="12" rx="3.5" fill="currentColor" fill-opacity=".08" />
                      <path d="M12 3v4" />
                      <circle cx="12" cy="3" r="1.1" fill="currentColor" stroke="none" />
                      <circle cx="9" cy="13" r="1.1" fill="currentColor" stroke="none" />
                      <circle cx="15" cy="13" r="1.1" fill="currentColor" stroke="none" />
                      <path d="M9 16h6" />
                      <path d="M2.5 12H4M20 12h1.5" />
                    </svg>
                  </span>
                  <b>平台 Agent</b>
                </div>
                <span class="account-showcase-feature-desc">使用平台 Agent 能力</span>
              </li>
              <li>
                <div class="account-showcase-feature-head">
                  <span class="account-showcase-icon">
                    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                      <rect x="4" y="4" width="7" height="7" rx="2" fill="currentColor" fill-opacity=".1" />
                      <rect x="13" y="4" width="7" height="7" rx="2" />
                      <rect x="4" y="13" width="7" height="7" rx="2" />
                      <path d="M16.5 13v7M13 16.5h7" />
                      <circle cx="7.5" cy="7.5" r="1.1" fill="currentColor" stroke="none" />
                    </svg>
                  </span>
                  <b>内置 Skills</b>
                </div>
                <span class="account-showcase-feature-desc">办公检索开箱即用</span>
              </li>
              <li>
                <div class="account-showcase-feature-head">
                  <span class="account-showcase-icon">
                    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                      <circle cx="12" cy="12" r="3.2" fill="currentColor" fill-opacity=".1" />
                      <circle cx="5" cy="6" r="2" />
                      <circle cx="19" cy="6" r="2" />
                      <circle cx="5" cy="18" r="2" />
                      <circle cx="19" cy="18" r="2" />
                      <path d="M7 7l3 3M17 7l-3 3M7 17l3-3M17 17l-3-3" />
                      <circle cx="12" cy="12" r="1.1" fill="currentColor" stroke="none" />
                    </svg>
                  </span>
                  <b>模型网关</b>
                </div>
                <span class="account-showcase-feature-desc">统一模型接入与计量</span>
              </li>
              <li>
                <div class="account-showcase-feature-head">
                  <span class="account-showcase-icon">
                    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                      <rect x="3" y="4" width="18" height="14" rx="2.5" fill="currentColor" fill-opacity=".06" />
                      <path d="M3 8h18" />
                      <path d="M8 13l2 2-2 2" />
                      <path d="M13 17h4" />
                      <circle cx="6.5" cy="6" r=".9" fill="currentColor" stroke="none" />
                      <circle cx="9.2" cy="6" r=".9" fill="currentColor" stroke="none" />
                    </svg>
                  </span>
                  <b>本地工作台</b>
                </div>
                <span class="account-showcase-feature-desc">计划、上下文、工具一体化</span>
              </li>
            </ul>
          </div>

          <div class="account-showcase-foot">AgentHub 袋宝工作台 · 本地运行</div>
        </aside>

        <main class="account-auth-form-panel">
          <div class="account-auth-form-inner">
          <div class="account-auth-form-head">
            <div class="account-auth-form-title">欢迎使用袋宝工作台</div>
            <div class="account-auth-form-desc">登录或注册平台账号，开始本地 Agent 工作</div>
          </div>

          <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />

          <account-login-form ref="loginForm" :busy="busy" @login="login" />

          <div class="account-auth-form-foot">
            <el-button v-if="error" type="text" :disabled="busy" @click="refresh()">重新验证登录状态</el-button>
            <span>登录即表示同意平台使用规范</span>
          </div>
          </div>
        </main>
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
    appName: typeof __APP_NAME__ === "undefined" ? "AgentHub 袋宝工作台" : __APP_NAME__,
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
    window.addEventListener('platform-account-logout', this.logout);
    this.timer = setInterval(() => { if (this.account.loggedIn && !this.busy) this.refresh(false); }, 60000);
  },
  beforeDestroy() {
    clearInterval(this.timer);
    window.removeEventListener('platform-account-open', this.openPanel);
    window.removeEventListener('platform-account-unauthorized', this.expired);
    window.removeEventListener('platform-account-logout', this.logout);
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
        if (this.$refs.loginForm && this.$refs.loginForm.onLoginSuccess) {
          this.$refs.loginForm.onLoginSuccess();
        }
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
.account-gate {
  position: fixed;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 0;
  overflow: auto;
  background: #fff;
}
.account-gate::before {
  content: '';
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  height: 38px;
  -webkit-app-region: drag;
}
.account-auth-shell {
  display: grid;
  grid-template-columns: minmax(0, 1.05fr) minmax(0, 0.95fr);
  width: 100%;
  min-height: 100vh;
  margin: 0;
  overflow: hidden;
  background: #fff;
}
.account-auth-showcase {
  position: relative;
  display: flex;
  flex-direction: column;
  padding: 56px 64px;
  overflow: hidden;
  color: #1f2d3d;
  border-right: 1px solid #e4eaf3;
  background: linear-gradient(160deg, #f4f8ff 0%, #e9f1ff 48%, #eef2ff 100%);
}
.account-auth-showcase::before,
.account-auth-showcase::after {
  position: absolute;
  border-radius: 50%;
  content: '';
  pointer-events: none;
}
.account-auth-showcase::before {
  top: -120px;
  right: -100px;
  width: 320px;
  height: 320px;
  background: rgba(49, 94, 251, 0.06);
}
.account-auth-showcase::after {
  bottom: -160px;
  left: -120px;
  width: 360px;
  height: 360px;
  background: rgba(255, 255, 255, 0.55);
}
.account-showcase-brand {
  position: relative;
  z-index: 1;
  display: flex;
  align-items: center;
  gap: 12px;
}
.account-showcase-logo {
  width: 42px;
  height: 42px;
  padding: 6px;
  border-radius: 12px;
  background: #fff;
  object-fit: contain;
  box-sizing: border-box;
}
.account-showcase-title {
  color: #1f3b6d;
  font-size: 18px;
  font-weight: 700;
  letter-spacing: 0.2px;
}
.account-showcase-subtitle {
  margin-top: 4px;
  color: #6b7a99;
  font-size: 12px;
}
.account-showcase-body {
  width: 100%;
  max-width: 460px;
  margin: auto 0;
}
.account-showcase-heading {
  position: relative;
  z-index: 1;
  margin: 0 0 12px;
  color: #1f2d3d;
  font-size: 32px;
  line-height: 1.4;
  font-weight: 700;
  letter-spacing: 0.2px;
}
.account-showcase-desc {
  position: relative;
  z-index: 1;
  max-width: 420px;
  margin: 0 0 28px;
  color: #5b6b85;
  font-size: 14px;
  line-height: 1.8;
}
.account-showcase-features {
  position: relative;
  z-index: 1;
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
  margin: 0;
  padding: 0;
  list-style: none;
}
.account-showcase-features li {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: 10px;
  padding: 14px 16px;
  border: 1px solid rgba(49, 94, 251, 0.12);
  border-radius: 14px;
  background: rgba(255, 255, 255, 0.72);
  box-shadow: 0 8px 20px rgba(31, 45, 61, 0.04);
}
.account-showcase-feature-head {
  display: flex;
  align-items: center;
  gap: 10px;
}
.account-showcase-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 auto;
  width: 38px;
  height: 38px;
  border: 1px solid rgba(49, 94, 251, 0.16);
  border-radius: 12px;
  background: linear-gradient(145deg, #f3f7ff 0%, #dfe9ff 100%);
  color: #2f5df5;
  box-shadow: 0 8px 18px rgba(49, 94, 251, 0.1), inset 0 1px 0 rgba(255, 255, 255, 0.95);
  transition: transform 0.18s ease, box-shadow 0.18s ease;
}
.account-showcase-features li:hover .account-showcase-icon {
  transform: translateY(-1px);
  box-shadow: 0 10px 22px rgba(49, 94, 251, 0.16), inset 0 1px 0 rgba(255, 255, 255, 0.95);
}
.account-showcase-icon svg {
  display: block;
  width: 22px;
  height: 22px;
}
.account-showcase-feature-head b {
  display: block;
  color: #1f2d3d;
  font-size: 14px;
  font-weight: 600;
}
.account-showcase-feature-desc {
  display: block;
  color: #6b7a99;
  font-size: 12px;
  line-height: 1.6;
}
.account-showcase-foot {
  position: relative;
  z-index: 1;
  margin-top: 0;
  padding-top: 24px;
  color: #93a0b5;
  font-size: 12px;
}
.account-auth-form-panel {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 48px;
  background: #fff;
}
.account-auth-form-inner {
  width: min(440px, 100%);
}
.account-auth-form-head {
  margin-bottom: 22px;
}
.account-auth-form-title {
  color: #1f2937;
  font-size: 24px;
  font-weight: 700;
}
.account-auth-form-desc {
  margin-top: 8px;
  color: #8a94a6;
  font-size: 13px;
  line-height: 1.6;
}
.account-auth-form-panel .el-alert {
  margin-bottom: 16px;
}
.account-auth-form-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 20px;
  color: #a0a8b8;
  font-size: 12px;
}
.account-loading { color: #64748b; font-size: 14px; }
@media (max-width: 1180px) {
  .account-showcase-features {
    grid-template-columns: 1fr;
  }
}
@media (max-width: 860px) {
  .account-auth-shell {
    grid-template-columns: 1fr;
    min-height: 100vh;
  }
  .account-auth-showcase {
    display: none;
  }
  .account-auth-form-panel {
    padding: 36px 24px;
  }
}
.account-summary { display: flex; align-items: center; gap: 10px; margin: 4px 0 14px; }
.account-summary-avatar { width: 38px; height: 38px; border-radius: 50%; display: flex; align-items: center; justify-content: center; font-size: 16px; font-weight: 650; color: #fff; background: linear-gradient(135deg, #4c7df0, #6f4ff0); overflow: hidden; }
.account-summary-avatar img { width: 100%; height: 100%; object-fit: cover; display: block; }
.account-summary-name { font-size: 15px; font-weight: 600; color: #1f2937; }
.account-summary-row { margin: 8px 0; font-size: 14px; color: #374151; }
.account-summary-row.muted { color: #8a94a6; font-size: 12px; }
.account-summary-footer { margin-top: 8px; text-align: right; }
p { margin: 12px 0; }
</style>
