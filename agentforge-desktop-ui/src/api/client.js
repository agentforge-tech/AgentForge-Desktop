let infoPromise = null

export async function resolveServerInfo() {
  if (window.electronAPI && window.electronAPI.getLocalServerInfo) {
    if (!infoPromise) infoPromise = window.electronAPI.getLocalServerInfo()
    return infoPromise
  }
  return { baseUrl: '', token: '', runtime: 'browser' }
}

// 后端重启后端口与 token 都会变化，必须丢弃缓存重新获取，否则后续请求会 401 或连错端口。
export function invalidateServerInfo() {
  infoPromise = null
}

export async function authHeaders(extra = {}) {
  const { token } = await resolveServerInfo()
  const headers = { 'Content-Type': 'application/json', ...extra }
  if (token) headers['X-AgentForge-Desktop-Token'] = token
  return headers
}

export async function request(path, options = {}) {
  const { baseUrl } = await resolveServerInfo()
  const headers = await authHeaders(options.headers || {})
  const response = await fetch((baseUrl || '') + path, { ...options, headers })
  const text = await response.text()
  let body = null
  if (text) {
    try {
      body = JSON.parse(text)
    } catch (_error) {
      body = text
    }
  }
  if (!response.ok) {
    throw new Error((body && (body.msg || body.message)) || `HTTP ${response.status}`)
  }
  if (body && typeof body === 'object' && 'code' in body) {
    // 桌面自身接口成功码为 0；定时任务（agentforge-service-schedule）成功码为 200。
    if (body.code !== 0 && body.code !== 200) throw new Error(body.msg || '请求失败')
    return body.data
  }
  return body
}

export function post(path, payload) {
  return request(path, { method: 'POST', body: JSON.stringify(payload || {}) })
}
