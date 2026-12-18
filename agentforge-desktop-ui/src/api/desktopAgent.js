import { request, post } from './client'

export function fetchDesktopAgentStatus() {
  return request('/api/desktop-agent/status')
}

export function syncDesktopAgentResources() {
  return post('/api/desktop-agent/sync', {})
}

export function fetchDesktopResourcePage(type, params = {}) {
  const query = new URLSearchParams({
    currentPage: String(params.currentPage || 1),
    pageSize: String(params.pageSize || 12)
  })
  if (params.name) query.set('name', params.name)
  return request(`/api/desktop-agent/resources/${type}?${query.toString()}`)
}

export function bindDesktopResources(payload) {
  return post('/api/desktop-agent/resources/bind', payload)
}

export function queryDesktopKnowledge(params = {}) {
  return post('/api/desktop-agent/resources/knowledge/query', params)
}

export function queryDesktopPlugins(params = {}) {
  return post('/api/desktop-agent/resources/plugins/query', params)
}

export function fetchDesktopPluginMethods(pluginId) {
  return request(`/api/desktop-agent/resources/plugins/${pluginId}/methods`)
}

export function queryDesktopMcp(params = {}) {
  return post('/api/desktop-agent/resources/mcp/query', params)
}

export function queryDesktopAgents(params = {}) {
  return post('/api/desktop-agent/resources/agents/query', params)
}
