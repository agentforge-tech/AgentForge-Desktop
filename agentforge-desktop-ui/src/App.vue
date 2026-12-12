<template>
  <div
    class="app-shell"
    :class="{ 'is-mac': isMac, 'has-mac-titlebar': isMac && !isWorkbench }"
  >
    <div
      v-if="isMac && !isWorkbench"
      class="mac-window-titlebar"
      aria-hidden="true"
    ></div>
    <div v-if="!platformReady" class="app-boot"><i class="el-icon-loading"></i></div>
    <account-panel
      v-if="platformReady && platformEnabled"
      @authentication-change="authenticated = $event"
    />
    <main v-if="platformReady && (!platformEnabled || authenticated)" class="app-main">
      <router-view />
    </main>
  </div>
</template>

<script>
import AccountPanel from './components/account/AccountPanel.vue'
import { loadPlatformConf, platformConf } from './config/platform'
export default {
  name: 'App',
  components: {AccountPanel},
  data: () => ({platformReady: false, platformEnabled: false, authenticated: false}),
  computed: {
    isMac() {
      return Boolean(window.electronAPI && window.electronAPI.platform === 'darwin')
    },
    isWorkbench() {
      return Boolean(this.$route && this.$route.name === 'workbench')
    }
  },
  async created() {
    try {
      await loadPlatformConf()
      this.platformEnabled = platformConf.enabled
    } catch (e) {
      this.platformEnabled = false
    }
    this.platformReady = true
  }
}
</script>
<style scoped>
.app-boot { position: fixed; inset: 0; display: flex; align-items: center; justify-content: center; color: #64748b; }
</style>
