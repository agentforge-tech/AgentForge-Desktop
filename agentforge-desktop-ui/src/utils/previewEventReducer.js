import { normalizePreviewArtifacts } from './previewKind.js'

export function isPreviewEvent(event) {
  return Boolean(event && event.event === 'preview' && event.type === 'resource')
}

export function extractPreviewArtifacts(event) {
  if (!event) return []
  let content = event.content
  if (typeof content === 'string' && content.trim()) {
    try {
      content = JSON.parse(content)
    } catch (_error) {
      return []
    }
  }
  return normalizePreviewArtifacts(Array.isArray(content) ? content : [])
}

export function mergePreviewArtifacts(existing, incoming) {
  const result = []
  const indexByPath = new Map()
  ;(Array.isArray(existing) ? existing : []).forEach((item) => {
    if (!item || !item.path || indexByPath.has(item.path)) return
    indexByPath.set(item.path, result.length)
    result.push(item)
  })
  ;(Array.isArray(incoming) ? incoming : []).forEach((item) => {
    if (!item || !item.path) return
    if (indexByPath.has(item.path)) {
      result[indexByPath.get(item.path)] = { ...result[indexByPath.get(item.path)], ...item }
      return
    }
    indexByPath.set(item.path, result.length)
    result.push(item)
  })
  return result
}

export function collectPreviewArtifactsFromMessages(messages) {
  let result = []
  ;(Array.isArray(messages) ? messages : []).forEach((message) => {
    if (!message) return
    if (Array.isArray(message.previewArtifacts) && message.previewArtifacts.length) {
      result = mergePreviewArtifacts(result, message.previewArtifacts)
    }
  })
  return result
}
