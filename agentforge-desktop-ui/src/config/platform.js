import { config } from '../api/account'

// 平台接入开关：由 desktop-server 的 application.yml（agentforge.desktop.account.*）决定，
// 前端启动时经 /api/account/config 拉取；App 渲染主内容前必须完成加载。
export const platformConf = {
  loaded: false,
  enabled: false,
  baseUrl: '',
  webBaseUrl: 'http://127.0.0.1:81'
}

export async function loadPlatformConf() {
  const conf = await config()
  platformConf.enabled = Boolean(conf && conf.enabled)
  platformConf.baseUrl = (conf && conf.platformBaseUrl ? String(conf.platformBaseUrl) : '').replace(/\/+$/, '')
  const webBase = conf && conf.platformWebBaseUrl ? String(conf.platformWebBaseUrl) : ''
  platformConf.webBaseUrl = (webBase || 'http://127.0.0.1:81').replace(/\/+$/, '')
  platformConf.loaded = true
  return platformConf
}
