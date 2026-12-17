<template>
  <div class="agent-hub-workspace">
    <div class="agent-hub-tabs" role="tablist" aria-label="Agent 页面标签">
      <button
        v-for="tab in tabs"
        :key="tab.id"
        type="button"
        class="agent-hub-tab"
        :class="{ active: tab.id === activeTabId }"
        role="tab"
        :aria-selected="tab.id === activeTabId ? 'true' : 'false'"
        :title="tab.title"
        @click="activateTab(tab.id)"
      >
        <span class="agent-hub-tab-dot" aria-hidden="true"></span>
        <span class="agent-hub-tab-title">{{ tab.title }}</span>
        <span
          class="agent-hub-tab-close"
          role="button"
          title="关闭标签页"
          @click.stop="closeTab(tab.id)"
        ><i class="el-icon-close"></i></span>
      </button>
      <button
        type="button"
        class="agent-hub-tab-action"
        title="刷新当前页面"
        :disabled="!activeTab"
        @click="reloadActiveTab"
      ><i class="el-icon-refresh"></i></button>
    </div>

    <div class="agent-hub-frames">
      <webview
        v-for="tab in tabs"
        :key="'webview-' + tab.id"
        :data-tab-id="tab.id"
        class="agent-hub-frame"
        :src="tab.url"
        v-show="tab.id === activeTabId"
        allowpopups
      ></webview>
      <div v-if="!tabs.length" class="agent-hub-empty">
        <i class="el-icon-monitor"></i>
        <p>暂无可展示的平台页面</p>
      </div>
    </div>
  </div>
</template>

<script>
import { getAccountToken } from '../api/client'
import { config as fetchAccountConfig } from '../api/account'

export default {
  name: 'AgentHubWorkspace',
  props: {
    platformBaseUrl: { type: String, default: '' },
    userId: { type: [String, Number], default: '' }
  },
  data: () => ({
    tabs: [],
    activeTabId: null,
    tabSeed: 0,
    resolvedBaseUrl: ''
  }),
  computed: {
    activeTab() {
      return this.tabs.find((tab) => tab.id === this.activeTabId) || null
    }
  },
  created() {
    this.boundWebviews = new Set()
    if (window.electronAPI && window.electronAPI.onExternalOpen) {
      this.offExternalOpen = window.electronAPI.onExternalOpen((url) => this.openExternalUrl(url))
    }
    this.initialize()
  },
  mounted() {
    this.$nextTick(() => this.bindWebviewEvents())
  },
  updated() {
    this.bindWebviewEvents()
  },
  beforeDestroy() {
    if (this.offExternalOpen) {
      this.offExternalOpen()
      this.offExternalOpen = null
    }
  },
  methods: {
    async initialize() {
      this.resolvedBaseUrl = this.normalizedBaseUrl()
      if (!this.resolvedBaseUrl) {
        try {
          const conf = await fetchAccountConfig()
          const webBase = String((conf && conf.platformWebBaseUrl) || '').trim()
          this.resolvedBaseUrl = (webBase || 'http://127.0.0.1:81').replace(/\/+$/, '')
        } catch (_error) {
          this.resolvedBaseUrl = 'http://127.0.0.1:81'
        }
      }
      await this.syncPlatformSession()
      this.ensureSquareTab()
    },
    // 桌面账号登录态写入平台域 Cookie，内嵌页面打开即为已登录状态。
    async syncPlatformSession() {
      await this.syncSessionForUrl(this.normalizedBaseUrl())
    },
    async syncSessionForUrl(url) {
      const target = String(url || '').trim()
      const token = getAccountToken()
      if (!target || !token) return
      if (!window.electronAPI || !window.electronAPI.setPlatformSession) return
      try {
        await window.electronAPI.setPlatformSession({
          url: target,
          token,
          userId: this.userId
        })
      } catch (_error) {
        // Cookie 同步失败时仍允许页面加载，由平台自身登录态兜底
      }
    },
    normalizedBaseUrl() {
      return String(this.resolvedBaseUrl || this.platformBaseUrl || '').trim().replace(/\/+$/, '')
    },
    squareUrl() {
      const base = this.normalizedBaseUrl()
      return base ? `${base}/#/openAgent` : ''
    },
    isSquareUrl(url) {
      return typeof url === 'string' && /#\/openAgent(?:$|[/?])/.test(url)
    },
    isPlatformUrl(url) {
      const base = this.normalizedBaseUrl()
      if (!base) return false
      try {
        return new URL(url).origin === new URL(base).origin
      } catch (_error) {
        return false
      }
    },
    isAgentPageUrl(url) {
      return typeof url === 'string' && /#\/openagent\//i.test(url)
    },
    ensureSquareTab() {
      const url = this.squareUrl()
      if (!url) return
      const existing = this.tabs.find((tab) => this.isSquareUrl(tab.url))
      if (existing) {
        this.activeTabId = existing.id
        return
      }
      this.pushTab({ title: 'Agent 广场', url })
    },
    activateTab(id) {
      this.activeTabId = id
    },
    pushTab({ title, url }) {
      if (!url) return
      const existing = this.tabs.find((tab) => tab.url === url)
      if (existing) {
        this.activeTabId = existing.id
        return existing
      }
      const tab = {
        id: ++this.tabSeed,
        title: title || 'Agent 页面',
        url
      }
      this.tabs.push(tab)
      this.activeTabId = tab.id
      this.$nextTick(() => this.bindWebviewEvents())
      return tab
    },
    // 平台页面内部 window.open 由 Electron 主进程回传，在这里转成标签页。
    async openExternalUrl(url) {
      if (!url || !/^https?:/i.test(url)) return
      const samePlatform = this.isPlatformUrl(url)
      if (this.isSquareUrl(url)) {
        if (samePlatform) this.ensureSquareTab()
        return
      }
      if (!samePlatform && !this.isAgentPageUrl(url)) return
      await this.syncSessionForUrl(url)
      this.pushTab({ title: 'Agent 对话', url })
    },
    closeTab(id) {
      const index = this.tabs.findIndex((tab) => tab.id === id)
      if (index < 0) return
      const wasActive = this.activeTabId === id
      this.tabs.splice(index, 1)
      if (wasActive) {
        const next = this.tabs[index] || this.tabs[index - 1]
        this.activeTabId = next ? next.id : null
      }
      if (!this.tabs.length) this.ensureSquareTab()
    },
    reloadActiveTab() {
      if (!this.activeTab) return
      const webview = this.webviewFor(this.activeTab.id)
      if (webview && typeof webview.reload === 'function') webview.reload()
    },
    webviewFor(tabId) {
      const list = this.$el.querySelectorAll('webview')
      for (let i = 0; i < list.length; i += 1) {
        if (String(list[i].getAttribute('data-tab-id')) === String(tabId)) return list[i]
      }
      return null
    },
    bindWebviewEvents() {
      if (!this.boundWebviews) return
      this.tabs.forEach((tab) => {
        if (this.boundWebviews.has(tab.id)) return
        const webview = this.webviewFor(tab.id)
        if (!webview) return
        webview.addEventListener('page-title-updated', (event) => {
          const title = event && event.title ? String(event.title).trim() : ''
          if (title) tab.title = title
        })
        webview.addEventListener('dom-ready', () => this.ensureWebviewAuth(webview, tab))
        this.boundWebviews.add(tab.id)
      })
    },
    // webview 可能有独立会话，页面 DOM 就绪后再补写一次 Cookie，避免平台左侧栏因未登录被隐藏。
    async ensureWebviewAuth(webview, tab) {
      if (!webview || tab.authSynced) return
      tab.authSynced = true
      const token = getAccountToken()
      if (!token) return
      const userId = this.userId == null ? '' : String(this.userId)
      const script = `(function () {
        try {
          if (('; ' + document.cookie).indexOf('; Admin-Token=') !== -1) return true;
          document.cookie = 'Admin-Token=' + ${JSON.stringify(token)} + '; path=/; max-age=604800';
          ${userId ? `document.cookie = 'dt_user_id=' + ${JSON.stringify(userId)} + '; path=/; max-age=604800';` : ''}
          return false;
        } catch (error) {
          return true;
        }
      })()`
      try {
        const hadCookie = await webview.executeJavaScript(script)
        if (!hadCookie) {
          if (typeof webview.loadURL === 'function') webview.loadURL(tab.url)
          else webview.src = tab.url
        }
      } catch (_error) {
        // 注入失败时保持页面现状
      }
    }
  }
}
</script>

<style scoped>
.agent-hub-workspace {
  flex: 1;
  min-width: 0;
  min-height: 0;
  height: 100%;
  display: flex;
  flex-direction: column;
  background: #fff;
}

.agent-hub-tabs {
  display: flex;
  align-items: center;
  gap: 4px;
  min-height: 42px;
  padding: 6px 10px 0;
  overflow-x: auto;
  border-bottom: 1px solid #e5e7eb;
  background: #f3f5f9;
}

.agent-hub-tabs::-webkit-scrollbar {
  height: 4px;
}

.agent-hub-tabs::-webkit-scrollbar-thumb {
  border-radius: 4px;
  background: #d7dce5;
}

.agent-hub-tab {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  max-width: 220px;
  height: 32px;
  padding: 0 8px 0 12px;
  border: 1px solid transparent;
  border-bottom: 0;
  border-radius: 8px 8px 0 0;
  background: transparent;
  color: #64748b;
  font-size: 12.5px;
  cursor: pointer;
  white-space: nowrap;
}

.agent-hub-tab:hover {
  background: #e9eef7;
  color: #334155;
}

.agent-hub-tab.active {
  background: #fff;
  border-color: #e5e7eb;
  color: #1f2937;
  font-weight: 600;
}

.agent-hub-tab-dot {
  width: 6px;
  height: 6px;
  flex: 0 0 auto;
  border-radius: 50%;
  background: #cbd5e1;
}

.agent-hub-tab.active .agent-hub-tab-dot {
  background: #315efb;
}

.agent-hub-tab-title {
  overflow: hidden;
  text-overflow: ellipsis;
}

.agent-hub-tab-close {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 18px;
  height: 18px;
  border-radius: 5px;
  color: #94a3b8;
  font-size: 11px;
}

.agent-hub-tab-close:hover {
  background: #e2e8f0;
  color: #475569;
}

.agent-hub-tab-action {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  margin: 0 2px 4px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: #64748b;
  cursor: pointer;
}

.agent-hub-tab-action:hover:not(:disabled) {
  background: #e9eef7;
  color: #315efb;
}

.agent-hub-tab-action:disabled {
  cursor: default;
  opacity: 0.45;
}

.agent-hub-frames {
  position: relative;
  flex: 1;
  min-width: 0;
  min-height: 0;
  background: #fff;
}

.agent-hub-frame {
  position: absolute;
  inset: 0;
  display: flex;
  width: 100%;
  height: 100%;
  border: 0;
}

.agent-hub-empty {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  color: #94a3b8;
  font-size: 13px;
}

.agent-hub-empty i {
  font-size: 34px;
  opacity: 0.5;
}
</style>
