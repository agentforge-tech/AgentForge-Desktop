import { post } from './client'

const PREVIEW_BASE = '/api/agent/sessions/preview'

export function querySessionPreview(sessionId) {
  return post(PREVIEW_BASE + '/query', { sessionId })
}

export function upsertSessionPreview(sessionId, previewContent) {
  return post(PREVIEW_BASE + '/upsert', { sessionId, previewContent })
}
