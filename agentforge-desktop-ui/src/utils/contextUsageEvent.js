export function isContextUsageEvent(event) {
  return Boolean(event && event.event === 'context' && event.type === 'usage')
}

export function extractContextUsage(event) {
  const content = event && event.content
  if (!content || typeof content !== 'object') return null
  const tokens = Number(content.tokens)
  if (!Number.isFinite(tokens)) return null
  const percent = Number(content.cacheUsedPercent)
  return {
    tokens: Math.max(0, Math.round(tokens)),
    cacheUsedPercent: Number.isFinite(percent)
      ? Math.max(0, Math.min(100, Math.round(percent)))
      : 0,
    step: Number(content.step) || 0
  }
}
