const { contextBridge, ipcRenderer, webUtils } = require('electron')

contextBridge.exposeInMainWorld('electronAPI', {
  platform: process.platform,
  getLocalServerInfo() {
    return ipcRenderer.invoke('local-agent:server-info')
  },
  readSystemSettings() {
    return ipcRenderer.invoke('local-agent:read-system-settings')
  },
  saveSystemSettings(settings) {
    return ipcRenderer.invoke('local-agent:save-system-settings', settings)
  },
  readLoginCredential() {
    return ipcRenderer.invoke('local-agent:read-login-credential')
  },
  saveLoginCredential(credential) {
    return ipcRenderer.invoke('local-agent:save-login-credential', credential)
  },
  clearLoginCredential() {
    return ipcRenderer.invoke('local-agent:clear-login-credential')
  },
  openPath(target) {
    return ipcRenderer.invoke('local-agent:open-path', target)
  },
  chooseDirectory(currentPath) {
    return ipcRenderer.invoke('local-agent:choose-directory', currentPath)
  },
  chooseSkillZip(currentPath) {
    return ipcRenderer.invoke('local-agent:choose-skill-zip', currentPath)
  },
  chooseResources(currentPath) {
    return ipcRenderer.invoke('local-agent:choose-resources', currentPath)
  },
  chooseResourceFiles(currentPath) {
    return ipcRenderer.invoke('local-agent:choose-resource-files', currentPath)
  },
  chooseResourceFolder(currentPath) {
    return ipcRenderer.invoke('local-agent:choose-resource-folder', currentPath)
  },
  describeResources(filePaths) {
    return ipcRenderer.invoke('local-agent:describe-resources', filePaths)
  },
  readClipboardText() {
    return ipcRenderer.invoke('local-agent:read-clipboard-text')
  },
  readClipboardResources() {
    return ipcRenderer.invoke('local-agent:read-clipboard-resources')
  },
  getPathForFile(file) {
    return webUtils.getPathForFile(file)
  },
  notifyTaskDone() {
    return ipcRenderer.invoke('local-agent:notify-task-done')
  },
  cancelTaskAttention() {
    return ipcRenderer.invoke('local-agent:cancel-task-attention')
  },
  listEnhancements() {
    return ipcRenderer.invoke('local-agent:enhancements:list')
  },
  detectEnhancement(id) {
    return ipcRenderer.invoke('local-agent:enhancements:detect', { id })
  },
  installEnhancement(id, mode) {
    return ipcRenderer.invoke('local-agent:enhancements:install', { id, mode })
  },
  restartBackend() {
    return ipcRenderer.invoke('local-agent:enhancements:restart-backend')
  },
  repairEnhancementPath(id) {
    return ipcRenderer.invoke('local-agent:enhancements:repair-path', { id })
  },
  onExternalOpen(callback) {
    const listener = (_event, url) => callback(url)
    ipcRenderer.on('local-agent:open-external-in-panel', listener)
    return () => ipcRenderer.removeListener('local-agent:open-external-in-panel', listener)
  },
  setPlatformSession(payload) {
    return ipcRenderer.invoke('local-agent:set-platform-session', payload)
  },
  clearPlatformSession(payload) {
    return ipcRenderer.invoke('local-agent:clear-platform-session', payload)
  },
  onBackendExit(callback) {
    const listener = (_event, payload) => callback(payload)
    ipcRenderer.on('local-agent:backend-exit', listener)
    return () => ipcRenderer.removeListener('local-agent:backend-exit', listener)
  }
})
